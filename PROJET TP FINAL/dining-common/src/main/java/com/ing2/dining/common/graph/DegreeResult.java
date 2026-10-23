package com.ing2.dining.common.graph;

import java.util.Map;

/**
 * Resultat partiel d'un Worker : degre sortant de chacun des noeuds de sa partition.
 *
 * @param taskId    identifiant de la tache traitee
 * @param workerId  identifiant du Worker
 * @param partition numero de partition
 * @param degrees   noeud -> degre sortant
 * @param durationMs duree de calcul cote Worker
 */
public record DegreeResult(
        String taskId,
        String workerId,
        int partition,
        Map<String, Integer> degrees,
        long durationMs) {

    public DegreeResult {
        degrees = degrees == null ? Map.of() : Map.copyOf(degrees);
    }
}
