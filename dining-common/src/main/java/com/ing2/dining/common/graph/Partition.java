package com.ing2.dining.common.graph;

import java.util.List;
import java.util.Map;

/**
 * Une partition du graphe : un sous-ensemble de noeuds et la liste d'adjacence
 * necessaire pour les traiter (noeuds de la partition uniquement).
 *
 * @param index     numero de partition (0..k-1)
 * @param nodes     noeuds attribues
 * @param adjacency noeud -> successeurs (uniquement pour les noeuds de la partition)
 */
public record Partition(int index, List<String> nodes, Map<String, List<String>> adjacency) {

    public Partition {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        adjacency = adjacency == null ? Map.of() : Map.copyOf(adjacency);
    }

    public int size() {
        return nodes.size();
    }
}
