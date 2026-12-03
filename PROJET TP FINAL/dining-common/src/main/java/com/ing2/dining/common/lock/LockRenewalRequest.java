package com.ing2.dining.common.lock;

import jakarta.validation.constraints.NotBlank;

/**
 * Renouvellement d'un bail existant.
 *
 * @param ownerId identifiant du detenteur courant
 * @param leaseId jeton d'acquisition non devinable
 * @param leaseMs duree ajoutee au bail a partir de l'heure du serveur
 */
public record LockRenewalRequest(@NotBlank String ownerId,
                                 @NotBlank String leaseId,
                                 long leaseMs) {

    public LockRenewalRequest {
        leaseMs = leaseMs <= 0 ? 30_000 : Math.min(leaseMs, LockRequest.MAX_LEASE_MS);
    }
}
