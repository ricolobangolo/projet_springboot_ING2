package com.ing2.dining.common.protocol;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Demande diffuse par un philosophe souhaitant manger (section 3.3).
 * Chaque demande porte l'identifiant du demandeur et un horodatage logique.
 *
 * @param requestId    identifiant unique de la demande (idempotence / retransmission)
 * @param requesterId  philosophe demandeur
 * @param lamportClock horodatage logique du demandeur
 * @param forkIds      fourchettes souhaitees (deux jetons)
 * @param requestedAt  horodatage physique (diagnostic uniquement)
 * @param attempt      numero de tentative, incremente en cas de retransmission
 */
public record TokenRequest(
        String requestId,
        String requesterId,
        long lamportClock,
        List<Integer> forkIds,
        Instant requestedAt,
        int attempt) {

    /**
     * Ordre total deterministe : horodatage logique puis identifiant du demandeur.
     * Cet ordre garantit l'equite (FIFO logique) entre demandes concurrentes.
     */
    public static final Comparator<TokenRequest> TOTAL_ORDER =
            Comparator.comparingLong(TokenRequest::lamportClock)
                    .thenComparing(TokenRequest::requesterId);

    public TokenRequest {
        forkIds = forkIds == null ? List.of() : List.copyOf(forkIds);
        requestedAt = requestedAt == null ? Instant.now() : requestedAt;
    }

    public TokenRequest withAttempt(int newAttempt) {
        return new TokenRequest(requestId, requesterId, lamportClock, forkIds, requestedAt, newAttempt);
    }
}
