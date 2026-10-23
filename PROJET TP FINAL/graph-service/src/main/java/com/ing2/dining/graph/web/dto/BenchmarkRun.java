package com.ing2.dining.graph.web.dto;

/**
 * Resultat d'une configuration du benchmark.
 *
 * @param workers   nombre de Workers
 * @param averageMs duree moyenne du calcul distribue
 * @param minMs     duree minimale observee
 * @param maxMs     duree maximale observee
 * @param speedup   acceleration par rapport au calcul sequentiel
 * @param correct   vrai si le resultat distribue coincide avec la reference sequentielle
 */
public record BenchmarkRun(
        int workers,
        double averageMs,
        long minMs,
        long maxMs,
        double speedup,
        boolean correct) {
}
