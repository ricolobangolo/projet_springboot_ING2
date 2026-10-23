package com.ing2.dining.monitor.domain;

import java.time.Instant;
import java.util.List;

/**
 * Vue d'un philosophe pour le tableau de bord.
 *
 * @param philosopherId identifiant
 * @param state         etat reconstruit (THINKING, HUNGRY, EATING)
 * @param meals         nombre de repas termines (evenements EATING)
 * @param lamportClock  derniere valeur connue de son horloge logique
 * @param lastEventAt   horodatage du dernier evenement recu
 * @param forksHeld     fourchettes actuellement detenues
 * @param waitingSinceMs duree d'attente courante en ms, {@code null} si le philosophe ne mange pas et n'attend pas
 * @param starved       vrai si l'attente depasse le seuil de famine configure
 * @param averageWaitMs temps d'attente moyen observe (HUNGRY -> EATING), {@code null} si inconnu
 * @param events        nombre d'evenements recus
 */
public record PhilosopherView(
        String philosopherId,
        String state,
        long meals,
        long lamportClock,
        Instant lastEventAt,
        List<Integer> forksHeld,
        Long waitingSinceMs,
        boolean starved,
        Double averageWaitMs,
        long events) {

    public PhilosopherView {
        forksHeld = forksHeld == null ? List.of() : List.copyOf(forksHeld);
    }
}
