package com.ing2.dining.supervisor.domain;

import java.time.Instant;

/**
 * Violation detectee : une fourchette a ete attribuee alors qu'elle etait deja detenue
 * par un autre philosophe (double attribution). Signature typique d'une section critique
 * non protegee (section 3.1).
 *
 * @param forkId        fourchette concernee
 * @param previousHolder detenteur au moment de la violation
 * @param newHolder     philosophe a qui la fourchette vient d'etre attribuee
 * @param detectedAt    instant de detection
 */
public record ForkViolation(int forkId, String previousHolder, String newHolder, Instant detectedAt) {
}
