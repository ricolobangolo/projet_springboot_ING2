package com.ing2.dining.common.graph;

import java.util.List;
import java.util.Map;

/**
 * Reponse d'un Worker a une demande d'expansion de frontiere de BFS.
 *
 * <p>Le Worker ne repond que pour les noeuds de la frontiere qu'il possede. Pour
 * chacun, il renvoie la liste de ses successeurs. Le Master peut ainsi reconstruire
 * un chemin (chaque noeud decouvert connait son predecesseur) et non seulement un
 * booleen d'accessibilite.
 *
 * @param taskId     identifiant de la tache traitee
 * @param workerId   identifiant du Worker
 * @param successors noeud de frontiere -> successeurs (noeuds traites uniquement)
 * @param handled    noeuds de la frontiere effectivement traites par ce Worker
 */
public record ExpansionResult(
        String taskId,
        String workerId,
        Map<String, List<String>> successors,
        List<String> handled) {

    public ExpansionResult {
        successors = successors == null ? Map.of() : Map.copyOf(successors);
        handled = handled == null ? List.of() : List.copyOf(handled);
    }

    /** Tous les successeurs decouverts, sans doublon, dans l'ordre d'iteration. */
    public List<String> discovered() {
        return successors.values().stream()
                .flatMap(List::stream)
                .distinct()
                .toList();
    }
}
