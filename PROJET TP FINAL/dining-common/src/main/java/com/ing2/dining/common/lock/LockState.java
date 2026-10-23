package com.ing2.dining.common.lock;

import java.time.Instant;

/**
 * Etat d'un verrou distribue, expose pour l'observation et les tests.
 *
 * @param lockName  nom du verrou
 * @param ownerId   detenteur courant, {@code null} si libre
 * @param leaseId   bail courant, {@code null} si libre
 * @param acquiredAt instant d'acquisition
 * @param expiresAt instant d'expiration du bail
 */
public record LockState(String lockName, String ownerId, String leaseId, Instant acquiredAt, Instant expiresAt) {

    public boolean free() {
        return ownerId == null;
    }
}
