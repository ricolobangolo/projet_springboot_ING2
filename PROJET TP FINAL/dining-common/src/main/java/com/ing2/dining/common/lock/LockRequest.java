package com.ing2.dining.common.lock;

/**
 * Demande d'acquisition d'un verrou distribue.
 *
 * @param ownerId   identifiant du demandeur (philosophe)
 * @param timeoutMs duree maximale d'attente avant refus
 * @param leaseMs   duree du bail ; le verrou est automatiquement libere a l'expiration
 *                  si le detenteur ne le renouvelle pas (tolerance aux pannes)
 */
public record LockRequest(String ownerId, long timeoutMs, long leaseMs) {

    public LockRequest {
        timeoutMs = timeoutMs <= 0 ? 2_000 : timeoutMs;
        leaseMs = leaseMs <= 0 ? 30_000 : leaseMs;
    }
}
