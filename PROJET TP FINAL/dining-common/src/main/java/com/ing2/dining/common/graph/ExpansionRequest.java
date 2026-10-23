package com.ing2.dining.common.graph;

import java.util.List;

/**
 * Demande d'expansion d'une frontiere de BFS adressee a un Worker.
 * Le Worker repond par les successeurs des noeuds de la frontiere qu'il connait.
 *
 * @param taskId   identifiant de la tache (idempotence)
 * @param frontier noeuds dont on veut les successeurs
 */
public record ExpansionRequest(String taskId, List<String> frontier) {

    public ExpansionRequest {
        frontier = frontier == null ? List.of() : List.copyOf(frontier);
    }
}
