package com.ing2.dining.common.lock;

/**
 * Reponse a une demande de verrou distribue.
 *
 * @param granted vrai si le verrou a ete obtenu
 * @param lockName nom du verrou (par exemple {@code fork-3})
 * @param leaseId identifiant du bail a presenter lors de la liberation
 * @param ownerId detenteur du verrou lorsque {@code granted} est vrai
 * @param message explication lisible
 */
public record LockResponse(
        boolean granted,
        String lockName,
        String leaseId,
        String ownerId,
        String message) {

    public static LockResponse granted(String lockName, String leaseId, String ownerId) {
        return new LockResponse(true, lockName, leaseId, ownerId, "Verrou acquis");
    }

    public static LockResponse denied(String lockName, String ownerId, String reason) {
        return new LockResponse(false, lockName, null, ownerId, reason);
    }
}
