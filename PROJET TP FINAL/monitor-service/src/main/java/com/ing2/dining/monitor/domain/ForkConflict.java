package com.ing2.dining.monitor.domain;

import java.time.Instant;

/**
 * Conflit detecte sur une fourchette : elle a ete acquise par un philosophe alors
 * qu'un autre la detenait encore. C'est la violation de l'invariant d'exclusion
 * mutuelle que le moniteur recherche en continu.
 *
 * @param forkId       fourchette concernee
 * @param firstHolder  premier detenteur connu
 * @param secondHolder philosophe ayant acquis la fourchette en conflit
 * @param detectedAt   instant de detection
 */
public record ForkConflict(int forkId, String firstHolder, String secondHolder, Instant detectedAt) {
}
