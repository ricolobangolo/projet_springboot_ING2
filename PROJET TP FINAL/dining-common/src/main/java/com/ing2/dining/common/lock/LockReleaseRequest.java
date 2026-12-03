package com.ing2.dining.common.lock;

import jakarta.validation.constraints.NotBlank;

/**
 * Demande de liberation d'un verrou distribue.
 *
 * @param ownerId identifiant du demandeur
 * @param leaseId bail retourne lors de l'acquisition (protege contre une liberation abusive)
 */
public record LockReleaseRequest(@NotBlank String ownerId, @NotBlank String leaseId) {
}
