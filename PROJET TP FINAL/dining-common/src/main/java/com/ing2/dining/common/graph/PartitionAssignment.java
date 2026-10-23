package com.ing2.dining.common.graph;

import java.util.List;
import java.util.Map;

/**
 * Affectation d'une partition a un Worker (phase d'initialisation du calcul distribue).
 *
 * @param workerId  identifiant du Worker
 * @param partition numero de partition
 * @param adjacency liste d'adjacence de la partition
 */
public record PartitionAssignment(
        String workerId,
        int partition,
        Map<String, List<String>> adjacency) {

    public PartitionAssignment {
        adjacency = adjacency == null ? Map.of() : Map.copyOf(adjacency);
    }
}
