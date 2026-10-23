package com.ing2.dining.common.clock;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Horloge logique de Lamport, sure pour un usage concurrent.
 *
 * <p>Regles :
 * <ul>
 *   <li>avant d'emettre un message : {@code tick()} (incremente puis retourne) ;</li>
 *   <li>a la reception d'un message portant l'horodatage {@code remote} :
 *       {@code update(remote)} qui applique {@code max(local, remote) + 1}.</li>
 * </ul>
 *
 * <p>L'ordre obtenu est un ordre partiel : si {@code a -> b} (causalite) alors
 * {@code clock(a) < clock(b)}. L'inverse n'est pas vrai, ce qui justifie l'usage
 * d'un critere de departage (identifiant du philosophe) pour l'equite.
 */
public final class LamportClock {

    private final AtomicLong counter;

    public LamportClock() {
        this(0L);
    }

    public LamportClock(long initialValue) {
        this.counter = new AtomicLong(initialValue);
    }

    /** Incremente l'horloge et retourne la nouvelle valeur (emission d'un evenement). */
    public long tick() {
        return counter.incrementAndGet();
    }

    /** Applique {@code max(local, remote) + 1} puis retourne la nouvelle valeur (reception). */
    public long update(long remote) {
        return counter.updateAndGet(local -> Math.max(local, remote) + 1);
    }

    /** Valeur courante sans modification. */
    public long value() {
        return counter.get();
    }
}
