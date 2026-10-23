package com.ing2.dining.graph.web.dto;

/**
 * Parametres de generation d'un graphe synthetique.
 *
 * @param nodes         nombre de noeuds (defaut 1000)
 * @param averageDegree degre moyen vise (defaut 4)
 * @param seed          graine du generateur (defaut 42)
 */
public record GraphGenerationRequest(Integer nodes, Integer averageDegree, Long seed) {
}
