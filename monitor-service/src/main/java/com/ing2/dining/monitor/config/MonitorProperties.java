package com.ing2.dining.monitor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration du moniteur.
 *
 * @param maxEventsPerPhilosopher nombre maximal d'evenements conserves par philosophe
 * @param maxGlobalEvents         nombre maximal d'evenements conserves globalement
 * @param maxTrackedEventIds      taille du cache d'idempotence (retransmissions HTTP / Kafka)
 * @param starvationThresholdMs   seuil au-dela duquel une attente est consideree anormale
 */
@ConfigurationProperties(prefix = "app.monitor")
public record MonitorProperties(
        int maxEventsPerPhilosopher,
        int maxGlobalEvents,
        int maxTrackedEventIds,
        long starvationThresholdMs) {

    public MonitorProperties {
        maxEventsPerPhilosopher = maxEventsPerPhilosopher <= 0 ? 1_000 : maxEventsPerPhilosopher;
        maxGlobalEvents = maxGlobalEvents <= 0 ? 20_000 : maxGlobalEvents;
        maxTrackedEventIds = maxTrackedEventIds <= 0 ? 50_000 : maxTrackedEventIds;
        starvationThresholdMs = starvationThresholdMs <= 0 ? 5_000 : starvationThresholdMs;
    }
}
