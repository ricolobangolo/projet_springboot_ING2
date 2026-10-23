package com.ing2.dining.philosopher.runtime;

import java.time.Instant;
import java.util.List;

/**
 * Etat expose par un philosophe.
 *
 * @param philosopherId identifiant
 * @param mode          mode de repas courant
 * @param state         etat courant (THINKING, HUNGRY, EATING)
 * @param running       vrai si la boucle de vie tourne
 * @param meals         nombre de repas termines
 * @param lamportClock  valeur courante de l'horloge logique
 * @param lastEventAt   date du dernier evenement emis
 * @param forks         fourchettes du repas courant
 * @param waitingMs     duree d'attente courante en ms (0 si non applicable)
 * @param averageWaitMs temps d'attente moyen avant repas
 * @param lastError     dernier message d'erreur
 * @param eventsEmitted nombre d'evenements emis
 */
public record PhilosopherStatus(
        String philosopherId,
        String mode,
        String state,
        boolean running,
        long meals,
        long lamportClock,
        Instant lastEventAt,
        List<Integer> forks,
        long waitingMs,
        double averageWaitMs,
        String lastError,
        long eventsEmitted) {

    public PhilosopherStatus {
        forks = forks == null ? List.of() : List.copyOf(forks);
    }
}
