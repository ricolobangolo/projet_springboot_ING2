package com.ing2.dining.philosopher.runtime;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.clock.LamportClock;
import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.common.domain.PhilosopherState;
import com.ing2.dining.common.util.Ids;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.event.EventPublisher;
import com.ing2.dining.philosopher.strategy.EatingStrategy;

import jakarta.annotation.PostConstruct;

/**
 * Boucle de vie d'un philosophe : penser, avoir faim, manger, repenser.
 *
 * <p>La boucle s'execute dans un thread virtuel dedie. Chaque transition produit un
 * evenement horodate (HUNGRY, EATING, DONE) transmis au moniteur. La strategie
 * d'acces aux fourchettes est choisie par configuration ({@code app.philosopher.mode})
 * et peut etre changee a chaud.
 */
@Component
public class PhilosopherAgent {

    private static final Logger log = LoggerFactory.getLogger(PhilosopherAgent.class);
    private static final long EATING_OWNERSHIP_CHECK_MS = 250;

    private final PhilosopherProperties properties;
    private final EventPublisher eventPublisher;
    private final LamportClock clock;
    private final Map<EatingMode, EatingStrategy> strategies = new EnumMap<>(EatingMode.class);

    private final AtomicReference<EatingMode> mode;
    private final AtomicReference<PhilosopherState> state = new AtomicReference<>(PhilosopherState.THINKING);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong meals = new AtomicLong();
    private final AtomicLong eventsEmitted = new AtomicLong();
    private final AtomicLong totalWaitMs = new AtomicLong();
    private final AtomicLong waitCount = new AtomicLong();
    private final AtomicLong waitStartedAt = new AtomicLong();
    private final AtomicReference<Instant> lastEventAt = new AtomicReference<>();
    private final AtomicReference<String> lastError = new AtomicReference<>("");
    private final AtomicReference<List<Integer>> currentForks = new AtomicReference<>(List.of());

    private volatile Thread loopThread;
    /** Protege par this ; conserve un start demande pendant l'arret de l'ancienne boucle. */
    private boolean restartRequested;
    /** Protege par this ; evite d'interrompre une publication ou liberation terminale. */
    private boolean cleanupInProgress;

    public PhilosopherAgent(PhilosopherProperties properties,
                            EventPublisher eventPublisher,
                            LamportClock clock,
                            List<EatingStrategy> strategies) {
        this.properties = properties;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.mode = new AtomicReference<>(properties.mode());
        strategies.forEach(strategy -> this.strategies.put(strategy.mode(), strategy));
        if (!this.strategies.containsKey(properties.mode())) {
            throw new IllegalStateException("Aucune strategie pour le mode " + properties.mode());
        }
    }

    @PostConstruct
    void init() {
        if (properties.autoStart()) {
            start();
        }
    }

    /** Demarre la boucle si elle ne tourne pas deja. */
    public synchronized void start() {
        if (loopThread != null && loopThread.isAlive()) {
            if (!running.get()) {
                restartRequested = true;
                log.info("Philosophe {} : redemarrage differe jusqu'a la fin de l'ancienne boucle",
                        properties.id());
            }
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        launchLoop();
    }

    private void launchLoop() {
        state.set(PhilosopherState.THINKING);
        Thread next = Thread.ofVirtual()
                .name("philosopher-" + properties.id())
                .unstarted(this::loop);
        loopThread = next;
        next.start();
        log.info("Philosophe {} demarre en mode {}", properties.id(), currentMode());
    }

    /** Arrete la boucle et libere les fourchettes eventuellement detenues. */
    public synchronized void stop() {
        restartRequested = false;
        running.set(false);
        if (loopThread != null && !cleanupInProgress) {
            loopThread.interrupt();
        }
        log.info("Philosophe {} arrete", properties.id());
    }

    /** Change de strategie a chaud ; effectif au prochain cycle. */
    public void switchMode(EatingMode newMode) {
        if (!strategies.containsKey(newMode)) {
            throw new IllegalArgumentException("Mode non supporte : " + newMode);
        }
        EatingMode previous = mode.getAndSet(newMode);
        log.info("Philosophe {} : mode {} -> {}", properties.id(), previous, newMode);
    }

    public PhilosopherStatus status() {
        long waitingMs = 0;
        if (state.get() == PhilosopherState.HUNGRY && waitStartedAt.get() > 0) {
            waitingMs = Math.max(0, System.currentTimeMillis() - waitStartedAt.get());
        }
        return new PhilosopherStatus(
                properties.id(),
                currentMode().name(),
                state.get().name(),
                running.get(),
                meals.get(),
                clock.value(),
                lastEventAt.get(),
                currentForks.get(),
                waitingMs,
                averageWaitMs(),
                lastError.get(),
                eventsEmitted.get());
    }

    public String id() {
        return properties.id();
    }

    public List<Integer> wantedForks() {
        return properties.wantedForks();
    }

    public boolean isRunning() {
        return running.get();
    }

    public EatingMode currentMode() {
        return mode.get();
    }

    // ------------------------------------------------------------------ Boucle de vie

    private void loop() {
        emit(EventType.THINKING, List.of(), "demarrage de la boucle");
        try {
            while (running.get()) {
                think();
                if (!running.get()) {
                    break;
                }
                eatOnce();
            }
        } finally {
            state.set(PhilosopherState.THINKING);
            currentForks.set(List.of());
            running.set(false);
            boolean wasInterrupted = beginCleanup();
            try {
                emit(EventType.THINKING, List.of(), "arret de la boucle");
            } finally {
                endCleanup(wasInterrupted);
            }
            synchronized (this) {
                if (loopThread == Thread.currentThread()) {
                    loopThread = null;
                    if (restartRequested && running.compareAndSet(false, true)) {
                        restartRequested = false;
                        launchLoop();
                    }
                }
            }
        }
    }

    private void eatOnce() {
        List<Integer> forks = properties.wantedForks();
        EatingStrategy strategy = strategies.get(currentMode());

        state.set(PhilosopherState.HUNGRY);
        currentForks.set(forks);
        waitStartedAt.set(System.currentTimeMillis());
        emit(EventType.HUNGRY, forks, "demande des fourchettes " + forks);

        boolean acquired;
        try {
            acquired = strategy.acquire(forks);
        } catch (InterruptedException e) {
            try {
                // Certaines strategies peuvent conserver une partie des ressources
                // avant d'etre interrompues (notamment le mode de demonstration naive).
                releaseSafely(strategy, forks);
            } finally {
                currentForks.set(List.of());
                waitStartedAt.set(0);
                Thread.currentThread().interrupt();
            }
            return;
        } catch (RuntimeException e) {
            lastError.set(e.getMessage());
            log.warn("Philosophe {} : echec d'acquisition : {}", properties.id(), e.getMessage());
            acquired = false;
        }

        if (!running.get()) {
            releaseSafely(strategy, forks);
            return;
        }

        if (!acquired) {
            emit(EventType.FORK_DENIED, forks, "fourchettes indisponibles");
            state.set(PhilosopherState.THINKING);
            currentForks.set(List.of());
            waitStartedAt.set(0);
            emit(EventType.THINKING, List.of(), "attente avant nouvelle demande apres refus");
            pause(randomBetween(properties.retryDelayMs(), properties.retryDelayMs() * 2));
            return;
        }

        if (!maintainsOwnership(strategy, forks)) {
            interruptMeal(strategy, forks, "bail de coordination perdu avant le repas");
            return;
        }

        long waited = Math.max(0, System.currentTimeMillis() - waitStartedAt.get());
        totalWaitMs.addAndGet(waited);
        waitCount.incrementAndGet();
        waitStartedAt.set(0);

        state.set(PhilosopherState.EATING);
        emit(EventType.EATING, forks, "repas en cours (" + waited + " ms d'attente)");
        long eatingMs = randomBetween(properties.eatMinMs(), properties.eatMaxMs());
        if (!eatWhileMaintainingOwnership(strategy, forks, eatingMs)) {
            if (!running.get()) {
                currentForks.set(List.of());
                waitStartedAt.set(0);
                state.set(PhilosopherState.THINKING);
                publishAndRelease(strategy, forks, EventType.THINKING, "repas interrompu par l'arret");
                return;
            }
            interruptMeal(strategy, forks, "bail de coordination perdu pendant le repas");
            return;
        }

        currentForks.set(List.of());
        meals.incrementAndGet();
        state.set(PhilosopherState.THINKING);
        // Publier la fin avant de rendre les fourchettes : leur détenteur suivant
        // peut commencer et notifier EATING dès que release() transmet les jetons.
        publishAndRelease(strategy, forks, EventType.DONE, "repas termine");

        pause(properties.loopDelayMs());
    }

    private boolean eatWhileMaintainingOwnership(EatingStrategy strategy, List<Integer> forks, long durationMs) {
        long durationNanos = TimeUnit.MILLISECONDS.toNanos(durationMs);
        long startedAt = System.nanoTime();
        while (running.get()) {
            if (!maintainsOwnership(strategy, forks)) {
                return false;
            }
            long remainingNanos = durationNanos - (System.nanoTime() - startedAt);
            if (remainingNanos <= 0) {
                return true;
            }
            long sleepMs = Math.max(1, Math.min(EATING_OWNERSHIP_CHECK_MS,
                    TimeUnit.NANOSECONDS.toMillis(remainingNanos)));
            pause(sleepMs);
        }
        return false;
    }

    private boolean maintainsOwnership(EatingStrategy strategy, List<Integer> forks) {
        try {
            return strategy.maintainsOwnership(forks);
        } catch (RuntimeException e) {
            lastError.set(e.getMessage());
            log.warn("Philosophe {} : verification du bail impossible : {}", properties.id(), e.getMessage());
            return false;
        }
    }

    private void interruptMeal(EatingStrategy strategy, List<Integer> forks, String reason) {
        currentForks.set(List.of());
        waitStartedAt.set(0);
        state.set(PhilosopherState.THINKING);
        boolean wasInterrupted = beginCleanup();
        try {
            if (running.get()) {
                lastError.set(reason);
                emit(EventType.ERROR, forks, reason);
            }
            emit(EventType.THINKING, List.of(), "repas interrompu");
            strategy.release(forks);
        } finally {
            endCleanup(wasInterrupted);
        }
    }

    /**
     * Publie la transition avant la liberation, sans laisser l'interruption d'un
     * stop faire echouer l'appel reseau qui restitue les ressources.
     */
    private void publishAndRelease(EatingStrategy strategy, List<Integer> forks,
                                   EventType eventType, String details) {
        boolean wasInterrupted = beginCleanup();
        try {
            emit(eventType, List.of(), details);
            strategy.release(forks);
        } finally {
            endCleanup(wasInterrupted);
        }
    }

    private void releaseSafely(EatingStrategy strategy, List<Integer> forks) {
        boolean wasInterrupted = beginCleanup();
        try {
            strategy.release(forks);
        } finally {
            endCleanup(wasInterrupted);
        }
    }

    private boolean beginCleanup() {
        synchronized (this) {
            cleanupInProgress = true;
            return Thread.interrupted();
        }
    }

    private void endCleanup(boolean restoreInterrupt) {
        synchronized (this) {
            if (restoreInterrupt) {
                Thread.currentThread().interrupt();
            }
            cleanupInProgress = false;
        }
    }

    private void think() {
        state.set(PhilosopherState.THINKING);
        emit(EventType.THINKING, List.of(), "reflexion");
        pause(randomBetween(properties.thinkMinMs(), properties.thinkMaxMs()));
    }

    private double averageWaitMs() {
        long count = waitCount.get();
        return count == 0 ? 0.0 : (double) totalWaitMs.get() / count;
    }

    private void emit(EventType type, List<Integer> forks, String details) {
        PhilosopherEvent event = new PhilosopherEvent(
                Ids.newId("evt"),
                properties.id(),
                type,
                clock.tick(),
                Instant.now(),
                forks,
                details);
        lastEventAt.set(event.wallClock());
        eventsEmitted.incrementAndGet();
        try {
            eventPublisher.publish(event);
        } catch (RuntimeException e) {
            log.debug("Publication de l'evenement {} impossible : {}", event.eventId(), e.getMessage());
        }
    }

    private void pause(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static long randomBetween(long min, long max) {
        if (max <= min) {
            return min;
        }
        return ThreadLocalRandom.current().nextLong(min, max + 1);
    }
}
