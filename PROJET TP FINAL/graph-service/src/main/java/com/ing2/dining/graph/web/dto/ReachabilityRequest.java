package com.ing2.dining.graph.web.dto;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.PartitioningStrategy;

/**
 * Requete d'accessibilite distribuee (BFS par frontieres successives).
 *
 * @param graph      graphe complet
 * @param source     noeud de depart
 * @param target     noeud d'arrivee
 * @param partitions nombre de partitions (defaut : configuration)
 * @param strategy   strategie de partitionnement (defaut : configuration)
 */
public record ReachabilityRequest(
        GraphPayload graph,
        String source,
        String target,
        Integer partitions,
        PartitioningStrategy strategy) {
}
