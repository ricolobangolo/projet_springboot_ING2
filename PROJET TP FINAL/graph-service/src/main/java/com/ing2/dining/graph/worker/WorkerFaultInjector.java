package com.ing2.dining.graph.worker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Injection de pannes controlee pour les tests de resilience (point 6 de la section 5).
 *
 * <p>Une panne peut etre :
 * <ul>
 *   <li>{@code ERROR} : le Worker echoue systematiquement ;</li>
 *   <li>{@code FLAKY} : le Worker echoue les {@code failures} prochains appels puis
 *       redevient disponible (simule un redemarrage ou un resultat tardif) ;</li>
 *   <li>{@code SLOW} : le Worker repond normalement mais apres {@code delayMs}, ce qui
 *       permet de depasser le timeout du Master et de tester les reprises.</li>
 * </ul>
 */
public final class WorkerFaultInjector {

    public enum Mode {
        NONE,
        ERROR,
        FLAKY,
        SLOW
    }

    private volatile Mode mode = Mode.NONE;
    private volatile long delayMs;
    private final AtomicInteger remainingFailures = new AtomicInteger();

    public void configure(Mode mode, long delayMs, int failures) {
        this.mode = mode == null ? Mode.NONE : mode;
        this.delayMs = Math.max(0, delayMs);
        this.remainingFailures.set(Math.max(0, failures));
    }

    public void reset() {
        configure(Mode.NONE, 0, 0);
    }

    /** Point de controle appele au debut de chaque operation du Worker. */
    public void checkpoint() {
        Mode current = mode;
        switch (current) {
            case SLOW -> sleep(delayMs);
            case ERROR -> throw new IllegalStateException("panne injectee sur le Worker");
            case FLAKY -> {
                int remaining;
                while ((remaining = remainingFailures.get()) > 0) {
                    if (remainingFailures.compareAndSet(remaining, remaining - 1)) {
                        throw new IllegalStateException("panne transitoire injectee sur le Worker");
                    }
                }
            }
            case NONE -> {
                // rien a faire
            }
        }
    }

    public Mode mode() {
        return mode;
    }

    public long delayMs() {
        return delayMs;
    }

    public int remainingFailures() {
        return remainingFailures.get();
    }

    private static void sleep(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Worker interrompu pendant le delai injecte", e);
        }
    }

    /** Vue serialisable de l'etat des pannes, exposee par l'API du Worker. */
    public record Snapshot(String mode, long delayMs, int remainingFailures) {
    }

    public Snapshot snapshot() {
        return new Snapshot(mode.name(), delayMs, remainingFailures.get());
    }
}
