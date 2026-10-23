package com.ing2.dining.common.graph;

import java.util.List;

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
 * @param degraded   vrai si le Master a du calculer localement une partition dont le
 *                   Worker etait indisponible (resultat toujours correct, mais moins parallelise)
 */
public record ReachabilityResult(
        String source,
        String target,
        boolean reachable,
        int visited,
        int iterations,
        List<String> workersUsed,
        long durationMs,
        List<String> path,
        boolean degraded) {

    public ReachabilityResult {
        workersUsed = workersUsed == null ? List.of() : List.copyOf(workersUsed);
        path = path == null ? List.of() : List.copyOf(path);
    }
}
