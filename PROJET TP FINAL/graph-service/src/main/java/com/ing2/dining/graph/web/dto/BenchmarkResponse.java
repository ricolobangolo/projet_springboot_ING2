package com.ing2.dining.graph.web.dto;

import java.util.List;

/**
 * Rapport de performance comparant calcul sequentiel et calcul distribue.
 *
 * @param nodes        nombre de noeuds
 * @param edges        nombre d'arcs
 * @param averageDegree degre moyen effectif
 * @param sequentialMs duree du calcul sequentiel de reference
 * @param runs         mesures par nombre de Workers
 */
public record BenchmarkResponse(
        int nodes,
        int edges,
        double averageDegree,
        long sequentialMs,
        List<BenchmarkRun> runs) {

    public BenchmarkResponse {
        runs = runs == null ? List.of() : List.copyOf(runs);
    }
}
