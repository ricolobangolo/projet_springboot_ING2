package com.ing2.dining.graph.web.dto;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.ing2.dining.common.graph.PartitioningStrategy;

/**
 * Resultat consolide du calcul de degre.
 *
 * @param nodeCount           nombre de noeuds du graphe
 * @param edgeCount           nombre d'arcs
 * @param partitionCount      nombre de partitions effectives
 * @param crossPartitionEdges arcs reliant deux partitions (comptes une seule fois)
 * @param strategy            strategie utilisee
 * @param degrees             noeud -> degre sortant
 * @param workersUsed         Workers ayant contribue
 * @param attempts            nombre d'appels de calcul effectues (reprises comprises)
 * @param failures            pannes rencontrees et contournees
 * @param degraded            vrai si au moins une partition a ete calculee localement
 * @param durationMs          duree totale
 */
public record DegreeComputationResponse(
        int nodeCount,
        int edgeCount,
        int partitionCount,
        int crossPartitionEdges,
        PartitioningStrategy strategy,
        Map<String, Integer> degrees,
        List<String> workersUsed,
        int attempts,
        List<String> failures,
        boolean degraded,
        long durationMs) {

    public DegreeComputationResponse {
        degrees = degrees == null
                ? Map.of()
                : Collections.unmodifiableMap(new TreeMap<>(degrees));
        workersUsed = workersUsed == null ? List.of() : List.copyOf(workersUsed);
        failures = failures == null ? List.of() : List.copyOf(failures);
    }
}
