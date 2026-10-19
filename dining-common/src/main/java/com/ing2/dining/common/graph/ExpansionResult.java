package com.ing2.dining.common.graph;

import java.util.List;

/**
 * Reponse d'un Worker a une demande d'expansion de frontiere.
 *
 * @param taskId     identifiant de la tache traitee
 * @param workerId   identifiant du Worker
 * @param discovered successeurs decouverts (deja restreints aux noeuds connus du Worker)
 * @param handled    noeuds de la frontiere effectivement traites par ce Worker
 */
public record ExpansionResult(
        String taskId,
        String workerId,
        List<String> discovered,
        List<String> handled) {

    public ExpansionResult {
        discovered = discovered == null ? List.of() : List.copyOf(discovered);
        handled = handled == null ? List.of() : List.copyOf(handled);
    }
}
