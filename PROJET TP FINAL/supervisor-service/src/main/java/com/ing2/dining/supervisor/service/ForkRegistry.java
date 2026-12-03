package com.ing2.dining.supervisor.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.domain.ForkResponse;
import com.ing2.dining.common.domain.ForkState;
import com.ing2.dining.supervisor.config.SupervisorProperties;
import com.ing2.dining.supervisor.domain.Fork;
import com.ing2.dining.supervisor.domain.ForkViolation;

/**
 * Registre des fourchettes du superviseur.
 *
 * <p>Deux chemins d'acquisition coexistent volontairement :
 * <ul>
 *   <li>{@link #acquireUnsafe} : lecture de l'etat, puis ecriture, sans verrou. Entre les
 *       deux, plusieurs threads peuvent observer la meme fourchette comme libre et se la
 *       voir attribuer : c'est la faille de la section 3.1. Un delai configurable
 *       ({@code app.supervisor.unsafe-delay-micros}) est insere pour rendre la course
 *       reproductible dans les demonstrations et les tests.</li>
 *   <li>{@link #acquireLocked} : la meme sequence est protegee par un verrou equitable
 *       ({@link ReentrantLock#ReentrantLock(boolean)}), ce qui rend la section critique
 *       atomique (section 3.2) et garantit l'equite entre demandeurs.</li>
 * </ul>
 *
 * <p>Le registre tient egalement un compteur de violations (double attribution) utilise
 * par les tests de concurrence et par le tableau de bord.
 */
@Component
public class ForkRegistry {

    private static final Logger log = LoggerFactory.getLogger(ForkRegistry.class);

    private final Map<Integer, Fork> forks = new ConcurrentHashMap<>();
    /*
     * Les operations ordinaires partagent le verrou de lecture : les demandes
     * non-verrouillees restent donc concurrentes et peuvent toujours demontrer la course.
     * Les changements de mode et reset prennent le verrou d'ecriture pour ne pas couper
     * une acquisition/liberation en deux.
     */
    private final ReentrantReadWriteLock lifecycle = new ReentrantReadWriteLock(true);
    private final ReentrantLock mutex = new ReentrantLock(true);

    private final AtomicBoolean locked;
    private final AtomicLong unsafeDelayMicros;
    private final AtomicLong granted = new AtomicLong();
    private final AtomicLong denied = new AtomicLong();
    private final Queue<ForkViolation> violations = new ConcurrentLinkedQueue<>();

    public ForkRegistry(SupervisorProperties properties) {
        for (int i = 1; i <= properties.forkCount(); i++) {
            forks.put(i, new Fork(i));
        }
        this.locked = new AtomicBoolean(properties.locked());
        this.unsafeDelayMicros = new AtomicLong(properties.unsafeDelayMicros());
    }

    // ------------------------------------------------------------------ API publique

    /** Acquisition avec le mode courant (verrouille par defaut). */
    public ForkResponse acquire(String philosopherId, List<Integer> forkIds) {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return acquireForCurrentMode(philosopherId, forkIds);
        } finally {
            gate.unlock();
        }
    }

    /**
     * Acquisition protegee par le verrou : verification et reservation sont atomiques.
     * Aucune double attribution n'est possible.
     */
    public ForkResponse acquireLocked(String philosopherId, List<Integer> forkIds) {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return acquireWithMutex(philosopherId, forkIds);
        } finally {
            gate.unlock();
        }
    }

    /**
     * Acquisition non protegee (version naive). Un court delai separe la lecture de
     * l'ecriture : des demandes concurrentes peuvent donc obtenir la meme fourchette.
     */
    public ForkResponse acquireUnsafe(String philosopherId, List<Integer> forkIds) {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return tryAcquire(philosopherId, forkIds, true);
        } finally {
            gate.unlock();
        }
    }

    /**
     * Liberation des fourchettes detenues par le philosophe. Une fourchette detenue par
     * un autre philosophe n'est pas liberee : le superviseur ne permet pas de restituer
     * la fourchette d'autrui.
     */
    public ForkResponse release(String philosopherId, List<Integer> forkIds) {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            if (invalidPhilosopherId(philosopherId)) {
                return denyInvalidPhilosopher();
            }
            if (locked.get()) {
                mutex.lock();
                try {
                    return doRelease(philosopherId, forkIds);
                } finally {
                    mutex.unlock();
                }
            }
            return doRelease(philosopherId, forkIds);
        } finally {
            gate.unlock();
        }
    }

    private ForkResponse doRelease(String philosopherId, List<Integer> forkIds) {
        List<Integer> released = new ArrayList<>();
        for (Integer forkId : forkIds) {
            Fork fork = forks.get(forkId);
            if (fork == null) {
                continue;
            }
            if (fork.holderId() != null && fork.holderId().equals(philosopherId)) {
                fork.free();
                released.add(forkId);
            }
        }
        return new ForkResponse(true, released, null, "Fourchettes liberees par " + philosopherId);
    }

    /**
     * Liberation naive, sans controle de propriete : reproduit la faille d'un superviseur
     * qui "accepte la liberation" sans verifier qui detient la fourchette.
     */
    public ForkResponse releaseUnsafe(String philosopherId, List<Integer> forkIds) {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            if (invalidPhilosopherId(philosopherId)) {
                return denyInvalidPhilosopher();
            }
            List<Integer> released = new ArrayList<>();
            for (Integer forkId : forkIds) {
                Fork fork = forks.get(forkId);
                if (fork == null) {
                    continue;
                }
                if (!fork.isFree() && !fork.holderId().equals(philosopherId)) {
                    violations.add(new ForkViolation(forkId, fork.holderId(), philosopherId, Instant.now()));
                }
                fork.free();
                released.add(forkId);
            }
            return new ForkResponse(true, released, null, "Liberation naive par " + philosopherId);
        } finally {
            gate.unlock();
        }
    }

    // ------------------------------------------------------------------ Lecture d'etat

    public List<ForkState> snapshot() {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return forks.values().stream()
                    .sorted((a, b) -> Integer.compare(a.forkId(), b.forkId()))
                    .map(f -> new ForkState(f.forkId(), f.holderId(), f.isFree(), f.version()))
                    .toList();
        } finally {
            gate.unlock();
        }
    }

    public Optional<ForkState> fork(int forkId) {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return Optional.ofNullable(forks.get(forkId))
                    .map(f -> new ForkState(f.forkId(), f.holderId(), f.isFree(), f.version()));
        } finally {
            gate.unlock();
        }
    }

    public List<ForkViolation> violations() {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return List.copyOf(violations);
        } finally {
            gate.unlock();
        }
    }

    public Stats stats() {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            return new Stats(forks.size(), granted.get(), denied.get(), violations.size(),
                    locked.get(), unsafeDelayMicros.get());
        } finally {
            gate.unlock();
        }
    }

    public Map<String, Object> info() {
        Lock gate = lifecycle.readLock();
        gate.lock();
        try {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("forkCount", forks.size());
            info.put("locked", locked.get());
            info.put("unsafeDelayMicros", unsafeDelayMicros.get());
            info.put("strategy", locked.get() ? "SUPERVISEUR_AVEC_VERROU" : "SUPERVISEUR_NAIF_SANS_VERROU");
            return info;
        } finally {
            gate.unlock();
        }
    }

    // ------------------------------------------------------------------ Pilotage (demo/tests)

    public void setLocked(boolean value) {
        Lock gate = lifecycle.writeLock();
        gate.lock();
        try {
            locked.set(value);
            log.info("Mode du superviseur : {}", value ? "VERROUILLE" : "NON VERROUILLE");
        } finally {
            gate.unlock();
        }
    }

    public boolean isLocked() {
        return locked.get();
    }

    public void setUnsafeDelayMicros(long micros) {
        unsafeDelayMicros.set(Math.clamp(micros, 0, SupervisorProperties.MAX_UNSAFE_DELAY_MICROS));
    }

    public void reset() {
        Lock gate = lifecycle.writeLock();
        gate.lock();
        try {
            forks.values().forEach(Fork::free);
            granted.set(0);
            denied.set(0);
            violations.clear();
        } finally {
            gate.unlock();
        }
    }

    // ------------------------------------------------------------------ Interne

    private ForkResponse acquireForCurrentMode(String philosopherId, List<Integer> forkIds) {
        return locked.get()
                ? acquireWithMutex(philosopherId, forkIds)
                : tryAcquire(philosopherId, forkIds, true);
    }

    private ForkResponse acquireWithMutex(String philosopherId, List<Integer> forkIds) {
        mutex.lock();
        try {
            return tryAcquire(philosopherId, forkIds, false);
        } finally {
            mutex.unlock();
        }
    }

    private ForkResponse denyInvalidPhilosopher() {
        denied.incrementAndGet();
        return ForkResponse.denied(-1, "Identifiant du philosophe obligatoire");
    }

    private static boolean invalidPhilosopherId(String philosopherId) {
        return philosopherId == null || philosopherId.isBlank();
    }

    private ForkResponse tryAcquire(String philosopherId, List<Integer> forkIds, boolean detectRace) {
        if (invalidPhilosopherId(philosopherId)) {
            return denyInvalidPhilosopher();
        }
        if (forkIds == null || forkIds.isEmpty()) {
            return ForkResponse.denied(-1, "Aucune fourchette demandee");
        }

        // Phase 1 : lecture de l'etat des fourchettes.
        for (Integer forkId : forkIds) {
            Fork fork = forkId == null ? null : forks.get(forkId);
            if (fork == null) {
                denied.incrementAndGet();
                return ForkResponse.denied(forkId == null ? -1 : forkId,
                        "Fourchette inconnue : " + forkId);
            }
            if (!fork.isFree() && !fork.holderId().equals(philosopherId)) {
                denied.incrementAndGet();
                return ForkResponse.denied(forkId,
                        "Fourchette " + forkId + " deja detenue par " + fork.holderId());
            }
        }

        // Fenetre de course : entre la verification et la reservation, l'etat peut changer.
        if (detectRace && unsafeDelayMicros.get() > 0) {
            sleepMicros(unsafeDelayMicros.get());
        }

        // Phase 2 : reservation. En mode non verrouille, la double attribution est possible.
        for (Integer forkId : forkIds) {
            Fork fork = forks.get(forkId);
            if (!fork.isFree() && !fork.holderId().equals(philosopherId)) {
                violations.add(new ForkViolation(forkId, fork.holderId(), philosopherId, Instant.now()));
                log.warn("DOUBLE ATTRIBUTION detectee : fourchette {} detenue par {} puis attribuee a {}",
                        forkId, fork.holderId(), philosopherId);
            }
            fork.assignTo(philosopherId);
        }

        granted.incrementAndGet();
        return ForkResponse.granted(philosopherId, forkIds);
    }

    private static void sleepMicros(long micros) {
        long millis = micros / 1000;
        int nanos = (int) ((micros % 1000) * 1000);
        try {
            Thread.sleep(millis, nanos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Statistiques du superviseur.
     *
     * @param forkCount        nombre de fourchettes
     * @param granted          nombre d'attributions reussies
     * @param denied           nombre de refus
     * @param violations       nombre de doubles attributions detectees
     * @param locked           mode courant
     * @param unsafeDelayMicros largeur de la fenetre de course en mode non verrouille
     */
    public record Stats(int forkCount, long granted, long denied, long violations,
                        boolean locked, long unsafeDelayMicros) {
    }
}
