package com.ing2.dining.philosopher.token;

import java.util.List;
import java.util.Map;

import com.ing2.dining.common.protocol.TokenRequest;

/**
 * Vue de l'etat local du protocole a jetons, exposee par {@code GET /api/token/state}.
 *
 * @param philosopherId     philosophe proprietaire de cet etat
 * @param ownedFork         fourchette possedee (Fi)
 * @param ownedTokenPresent vrai si le jeton de Fi est chez son proprietaire
 * @param ownedTokenHolder  dernier detenteur connu du jeton de Fi
 * @param borrowedTokens    jetons empruntes actuellement detenus
 * @param wantedForks       fourchettes demandees pour le repas courant
 * @param eating            vrai si le philosophe mange
 * @param activeRequestId   identifiant de la demande active, {@code null} sinon
 * @param pendingRequests   demandes en attente par fourchette
 */
public record TokenStateView(
        String philosopherId,
        int ownedFork,
        boolean ownedTokenPresent,
        String ownedTokenHolder,
        List<Integer> borrowedTokens,
        List<Integer> wantedForks,
        boolean eating,
        String activeRequestId,
        Map<Integer, List<TokenRequest>> pendingRequests) {

    public TokenStateView {
        borrowedTokens = borrowedTokens == null ? List.of() : List.copyOf(borrowedTokens);
        wantedForks = wantedForks == null ? List.of() : List.copyOf(wantedForks);
        pendingRequests = pendingRequests == null ? Map.of() : Map.copyOf(pendingRequests);
    }
}
