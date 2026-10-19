package com.ing2.dining.common.domain;

import java.util.List;

/**
 * Reponse du superviseur a une demande de fourchettes.
 *
 * @param granted     vrai si toutes les fourchettes demandees ont ete attribuees
 * @param forkIds     fourchettes effectivement attribuees
 * @param deniedFork  fourchette ayant provoque le refus, {@code null} sinon
 * @param message     explication lisible du resultat
 */
public record ForkResponse(boolean granted, List<Integer> forkIds, Integer deniedFork, String message) {

    public ForkResponse {
        forkIds = forkIds == null ? List.of() : List.copyOf(forkIds);
    }

    public static ForkResponse granted(String philosopherId, List<Integer> forks) {
        return new ForkResponse(true, forks, null, "Fourchettes attribuees a " + philosopherId);
    }

    public static ForkResponse denied(int forkId, String reason) {
        return new ForkResponse(false, List.of(), forkId, reason);
    }
}
