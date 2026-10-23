package com.ing2.dining.common.protocol;

import java.time.Instant;

/**
 * Transfert d'un jeton (droit exclusif d'utilisation d'une fourchette) entre deux
 * philosophes. Le jeton n'est pas une ressource physique : il represente le droit
 * d'acceder a la fourchette {@code forkId}, geree par son proprietaire initial.
 *
 * @param transferId identifiant unique du transfert (idempotence)
 * @param forkId     fourchette concernee
 * @param fromId     philosophe cedant le jeton
 * @param toId       philosophe destinataire
 * @param lamportClock horodatage logique du cedant
 * @param sentAt     horodatage physique
 */
public record TokenTransfer(
        String transferId,
        int forkId,
        String fromId,
        String toId,
        long lamportClock,
        Instant sentAt) {

    public TokenTransfer {
        sentAt = sentAt == null ? Instant.now() : sentAt;
    }
}
