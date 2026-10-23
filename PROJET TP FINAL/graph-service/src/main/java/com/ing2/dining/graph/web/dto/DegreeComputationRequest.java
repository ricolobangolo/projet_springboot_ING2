package com.ing2.dining.graph.web.dto;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.PartitioningStrategy;

/**
 * Requete de calcul du degre de chaque noeud.
 *
 * @param graph      graphe complet (le Master se charge du partitionnement)
 * @param partitions nombre de partitions souhaite (defaut : configuration)
 * @param strategy   strategie de partitionnement (defaut : configuration)
 */
public record DegreeComputationRequest(
        GraphPayload graph,
        Integer partitions,
        PartitioningStrategy strategy) {
}
