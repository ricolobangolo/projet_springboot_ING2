package com.ing2.dining.graph.config;

/**
 * Adresse d'un Worker connue du Master.
 *
 * @param id  identifiant logique (par exemple {@code worker-1})
 * @param url URL de base du microservice Worker
 */
public record WorkerEndpoint(String id, String url) {
}
