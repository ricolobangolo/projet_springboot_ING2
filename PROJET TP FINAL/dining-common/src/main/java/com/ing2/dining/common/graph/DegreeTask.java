package com.ing2.dining.common.graph;

import java.util.List;
import java.util.Map;

/**
 * Tache de calcul de degre confiee a un Worker : le Worker recoit la liste
 * d'adjacence des seuls noeuds qui lui sont attribues.
 *
 * <p>Comme le degre sortant d'un noeud se lit dans sa propre liste d'adjacence,
 * aucun arc n'est compte deux fois, meme lorsqu'il relie deux partitions
 * (reponse au point 4 de la section 5 du sujet).
 *
 * @param taskId    identifiant de la tache (idempotence : un resultat deja connu est ignore)
 * @param partition numero de partition
 * @param adjacency liste d'adjacence locale (noeud -> successeurs)
 */
public record DegreeTask(String taskId, int partition, Map<String, List<String>> adjacency) {

    public DegreeTask {
        adjacency = adjacency == null ? Map.of() : Map.copyOf(adjacency);
    }
}
