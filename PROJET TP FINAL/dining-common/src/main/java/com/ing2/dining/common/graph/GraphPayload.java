package com.ing2.dining.common.graph;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Graphe oriente transporte entre microservices.
 *
 * <p>Le graphe est transmis sous forme de listes de noeuds et d'arcs afin de rester
 * lisible en JSON. La methode {@link #adjacency()} produit la representation
 * d'adjacence utilisee par les algorithmes (degre, accessibilite).
 */
public record GraphPayload(List<String> nodes, List<Edge> edges) {

    public GraphPayload {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }

    /** Construit la liste d'adjacence (successeurs uniques, ordre d'insertion conserve). */
    public Map<String, List<String>> adjacency() {
        Map<String, List<String>> adjacency = new LinkedHashMap<>();
        for (String node : nodes) {
            adjacency.putIfAbsent(node, new ArrayList<>());
        }
        for (Edge edge : edges) {
            adjacency.computeIfAbsent(edge.from(), k -> new ArrayList<>());
            adjacency.computeIfAbsent(edge.to(), k -> new ArrayList<>());
            List<String> successors = adjacency.get(edge.from());
            if (!successors.contains(edge.to())) {
                successors.add(edge.to());
            }
        }
        return adjacency;
    }

    /** Ensemble des noeuds, arcs inclus (un noeud isole mais present dans un arc est retenu). */
    public Set<String> allNodes() {
        Set<String> all = new LinkedHashSet<>(nodes);
        for (Edge edge : edges) {
            all.add(edge.from());
            all.add(edge.to());
        }
        return all;
    }

    public int nodeCount() {
        return allNodes().size();
    }

    public int edgeCount() {
        return edges.size();
    }
}
