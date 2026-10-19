package com.ing2.dining.common.graph;

/**
 * Etat d'un Worker vu par le Master.
 *
 * @param workerId identifiant du Worker
 * @param url      URL de base du Worker
 * @param status   etat logique (UP, DOWN, DEGRADED)
 * @param lastSeenMs age du dernier contact en millisecondes
 */
public record WorkerInfo(String workerId, String url, String status, long lastSeenMs) {
}
