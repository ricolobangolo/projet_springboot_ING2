package com.ing2.dining.common.domain;

import java.util.List;

import jakarta.validation.constraints.NotBlank;

/**
 * Requete d'acquisition de fourchettes adressee au superviseur.
 * Dans la version "naive" le philosophe demande les deux fourchettes en une fois
 * (section 3.1), mais l'API accepte aussi une acquisition fourchette par fourchette
 * (section 3 du sujet : "interroge a nouveau le superviseur").
 */
public record ForkRequest(@NotBlank String philosopherId, List<Integer> forkIds) {

    public ForkRequest {
        forkIds = forkIds == null ? List.of() : List.copyOf(forkIds);
    }
}
