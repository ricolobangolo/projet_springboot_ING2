package com.ing2.dining.common.graph;

/**
 * Resultat final du calcul d'accessibilite produit par le Master.
 *
 * @param source     noeud de depart
 * @param target     noeud d'arrivee
 * @param reachable  vrai si un chemin source -> target existe
 * @param visited    nombre de noeuds explores
 * @param iterations nombre d'iterations de BFS distribue
 * @param workersUsed Workers sollicites
 * @param durationMs duree totale du calcul
 * @param path       un chemin valide source -> target lorsque {@code reachable} est vrai
 */
public record ReachabilityResult(
        String source,
        String target,
        boolean reachable,
        int visited,
        int iterations,
        java.util.List<String> workersUsed,
        long durationMs,
        java.util.List<String> path) {

    public ReachabilityResult {
        workersUsed = workersUsed == null ? java.util.List.of() : java.util.List.copyOf(workersUsed);
        path = path == null ? java.util.List.of() : java.util.List.copyOf(path);
    }
}
