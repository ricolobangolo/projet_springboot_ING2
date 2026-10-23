package com.ing2.dining.monitor.domain;

import java.time.Instant;
import java.util.List;

/**
 * Instantane du systeme expose au tableau de bord.
 *
 * @param generatedAt     instant de production de l'instantane
 * @param philosopherCount nombre de philosophes observes
 * @param totalEvents     evenements enregistres
 * @param totalMeals      repas servis (cumul des EATING)
 * @param totalDenials    refus de fourchettes ou de verrous
 * @param waiting         philosophes actuellement en attente
 * @param starved         philosophes en attente anormalement longue (famine)
 * @param forkConflicts   violations d'exclusion mutuelle detectees
 * @param philosophers    detail par philosophe
 */
public record DashboardSnapshot(
        Instant generatedAt,
        int philosopherCount,
        long totalEvents,
        long totalMeals,
        long totalDenials,
        long waiting,
        List<String> starved,
        List<ForkConflict> forkConflicts,
        List<PhilosopherView> philosophers) {

    public DashboardSnapshot {
        starved = starved == null ? List.of() : List.copyOf(starved);
        forkConflicts = forkConflicts == null ? List.of() : List.copyOf(forkConflicts);
        philosophers = philosophers == null ? List.of() : List.copyOf(philosophers);
    }
}
