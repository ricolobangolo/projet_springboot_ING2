package com.ing2.dining.graph.web.dto;

import com.ing2.dining.common.graph.PartitioningStrategy;

/**
 * Parametres du benchmark Master-Worker (point 7 de la section 5).
 *
 * @param nodes         taille du graphe
 * @param averageDegree degre moyen
 * @param maxWorkers    nombre maximal de Workers a tester
 * @param repetitions   repetitions par configuration
 * @param seed          graine de generation
 * @param strategy      strategie de partitionnement
 */
public record BenchmarkRequest(
        Integer nodes,
        Integer averageDegree,
        Integer maxWorkers,
        Integer repetitions,
        Long seed,
        PartitioningStrategy strategy) {
}
