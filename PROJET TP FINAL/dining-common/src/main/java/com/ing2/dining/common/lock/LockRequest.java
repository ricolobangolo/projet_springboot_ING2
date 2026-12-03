package com.ing2.dining.common.lock;

import jakarta.validation.constraints.NotBlank;

/**
 * Demande d'acquisition d'un verrou distribue.
 *
 * @param ownerId   identifiant du demandeur (philosophe)
 * @param timeoutMs duree maximale d'attente avant refus
 * @param leaseMs   duree du bail ; le verrou est automatiquement libere a l'expiration
 *                  si le detenteur ne le renouvelle pas (tolerance aux pannes)
 */
public record LockRequest(@NotBlank String ownerId, long timeoutMs, long leaseMs) {

    public static final long MAX_TIMEOUT_MS = 60_000;
    public static final long MAX_LEASE_MS = 86_400_000;

    public LockRequest {
        timeoutMs = timeoutMs <= 0 ? 2_000 : Math.min(timeoutMs, MAX_TIMEOUT_MS);
        leaseMs = leaseMs <= 0 ? 30_000 : Math.min(leaseMs, MAX_LEASE_MS);
    }
}
