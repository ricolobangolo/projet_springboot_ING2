package com.ing2.dining.common.lock;

/**
 * Demande de liberation d'un verrou distribue.
 *
 * @param ownerId identifiant du demandeur
 * @param leaseId bail retourne lors de l'acquisition (protege contre une liberation abusive)
 */
public record LockReleaseRequest(String ownerId, String leaseId) {
}
