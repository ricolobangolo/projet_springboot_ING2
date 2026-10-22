package com.ing2.dining.common.graph;

/**
 * Etat d'un Worker vu par le Master.
 *
 * @param workerId identifiant du Worker
 * @param url      URL de base du Worker
 * @param status   etat logique (UP ou DOWN)
 * @param lastSeenMs duree du ping de disponibilite en millisecondes
 */
public record WorkerInfo(String workerId, String url, String status, long lastSeenMs) {
}
