package com.ing2.dining.coordination.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.common.lock.LockState;
import com.ing2.dining.coordination.config.CoordinationProperties;

/**
 * Backend local du service de coordination.
 *
 * <p>Chaque verrou est materialise par un {@link Semaphore} equitable. Contrairement a
 * un {@code ReentrantLock}, un semaphore peut etre libere par un thread different de
 * celui qui l'a acquis : c'est indispensable dans un serveur HTTP ou l'acquisition et
 * la liberation arrivent sur des threads distincts.
 *
 * <p>Chaque acquisition cree un bail (leaseId + expiration). Un thread planifie libere
 * les baux expires, ce qui simule le comportement de ZooKeeper en cas de defaillance du
 * detenteur.
 */
@Component
@ConditionalOnProperty(name = "app.coordination.backend", havingValue = "local", matchIfMissing = true)
public class LocalLockManager implements DistributedLockManager {

    private static final Logger log = LoggerFactory.getLogger(LocalLockManager.class);

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final CoordinationProperties properties;

    public LocalLockManager(CoordinationProperties properties) {
        this.properties = properties;
    }

    @Override
    public LockResponse acquire(String lockName, LockRequest request) {
        Entry entry = entries.computeIfAbsent(lockName, name -> new Entry());
        boolean acquired;
        try {
            acquired = entry.semaphore.tryAcquire(request.timeoutMs(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return LockResponse.denied(lockName, request.ownerId(), "attente interrompue");
        }

        if (!acquired) {
            return LockResponse.denied(lockName, request.ownerId(), "verrou deja detenu");
        }

        String leaseId = UUID.randomUUID().toString();
        synchronized (entry) {
            entry.ownerId = request.ownerId();
            entry.leaseId = leaseId;
            entry.acquiredAt = Instant.now();
            entry.expiresAt = entry.acquiredAt.plusMillis(request.leaseMs());
            entry.held = true;
        }
        return LockResponse.granted(lockName, leaseId, request.ownerId());
    }

    @Override
    public boolean release(String lockName, LockReleaseRequest request) {
        Entry entry = entries.get(lockName);
        if (entry == null) {
            return false;
        }
        synchronized (entry) {
            if (!entry.held
                    || !Objects.equals(entry.leaseId, request.leaseId())
                    || !Objects.equals(entry.ownerId, request.ownerId())) {
                return false;
            }
            clear(entry);
            log.debug("Verrou {} libere par {}", lockName, request.ownerId());
            return true;
        }
    }

    @Override
    public boolean renew(String lockName, LockRenewalRequest request) {
        Entry entry = entries.get(lockName);
        if (entry == null) {
            return false;
        }
        synchronized (entry) {
            if (!entry.held
                    || !Objects.equals(entry.leaseId, request.leaseId())
                    || !Objects.equals(entry.ownerId, request.ownerId())) {
                return false;
            }
            Instant now = Instant.now();
            if (entry.expiresAt == null || !entry.expiresAt.isAfter(now)) {
                clear(entry);
                log.warn("Renouvellement refuse pour le bail expire du verrou {}", lockName);
                return false;
            }
            entry.expiresAt = now.plusMillis(request.leaseMs());
            return true;
        }
    }

    @Override
    public List<LockState> locks() {
        return entries.entrySet().stream()
                .filter(entry -> entry.getValue().held)
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> toState(entry.getKey(), entry.getValue()))
                .toList();
    }

    @Override
    public void reset() {
        entries.forEach((name, entry) -> {
            synchronized (entry) {
                if (entry.held) {
                    clear(entry);
                }
            }
        });
    }

    @Override
    public String backend() {
        return "local";
    }

    /** Libere les baux arrives a expiration (appele aussi directement par les tests). */
    @Scheduled(fixedDelayString = "${app.coordination.reaper-delay-ms:1000}")
    public void expireLeases() {
        Instant now = Instant.now();
        entries.forEach((name, entry) -> {
            String owner = null;
            boolean expired = false;
            synchronized (entry) {
                if (entry.held && entry.expiresAt != null && !entry.expiresAt.isAfter(now)) {
                    owner = entry.ownerId;
                    expired = true;
                    clear(entry);
                }
            }
            if (expired) {
                log.warn("Bail expire : verrou {} libere (detenteur {})", name, owner);
            }
        });
    }

    private static void clear(Entry entry) {
        entry.held = false;
        entry.ownerId = null;
        entry.leaseId = null;
        entry.acquiredAt = null;
        entry.expiresAt = null;
        entry.semaphore.release();
    }

    private static LockState toState(String name, Entry entry) {
        synchronized (entry) {
            return new LockState(name, entry.ownerId, entry.leaseId, entry.acquiredAt, entry.expiresAt);
        }
    }

    private static final class Entry {
        private final Semaphore semaphore = new Semaphore(1, true);
        private boolean held;
        private String ownerId;
        private String leaseId;
        private Instant acquiredAt;
        private Instant expiresAt;
    }
}
