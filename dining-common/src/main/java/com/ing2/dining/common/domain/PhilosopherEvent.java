package com.ing2.dining.common.domain;

import java.time.Instant;
import java.util.List;

/**
 * Evenement horodate emis par un philosophe.
 *
 * @param eventId       identifiant unique de l'evenement
 * @param philosopherId identifiant du philosophe emetteur
 * @param type          type d'evenement
 * @param lamportClock  horloge logique locale du philosophe au moment de l'emission
 * @param wallClock     horodatage physique (observation, non utilise pour l'ordre causal)
 * @param forks         fourchettes concernees (peut etre vide)
 * @param details       message libre (cause d'un refus, identifiant de jeton, etc.)
 */
public record PhilosopherEvent(
        String eventId,
        String philosopherId,
        EventType type,
        long lamportClock,
        Instant wallClock,
        List<Integer> forks,
        String details) {

    public PhilosopherEvent {
        forks = forks == null ? List.of() : List.copyOf(forks);
        wallClock = wallClock == null ? Instant.now() : wallClock;
        details = details == null ? "" : details;
    }
}
