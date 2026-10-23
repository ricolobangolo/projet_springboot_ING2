package com.ing2.dining.graph.worker;

/**
 * Demande d'injection de panne adressee a un Worker (tests de resilience).
 *
 * @param mode      NONE, ERROR, FLAKY ou SLOW
 * @param delayMs   delai ajoute aux reponses en mode SLOW
 * @param failures  nombre d'echecs restants en mode FLAKY
 */
public record FaultRequest(String mode, long delayMs, int failures) {
}
