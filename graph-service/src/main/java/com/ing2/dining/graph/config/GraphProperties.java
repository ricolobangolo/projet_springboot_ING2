package com.ing2.dining.graph.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.ing2.dining.common.graph.PartitioningStrategy;

/**
 * Configuration du service de graphe.
 *
 * @param role                    MASTER, WORKER ou BOTH
 * @param workerId                identifiant du Worker porte par cette instance
 * @param transport               {@code http} (nominal) ou {@code in-process} (tests, benchmarks)
 * @param strategy                strategie de partitionnement par defaut
 * @param partitions              nombre de partitions par defaut
 * @param workerTimeoutMs         timeout d'un appel Master -> Worker
 * @param maxAttempts             tentatives Resilience4j par Worker
 * @param retryBackoffMs          attente entre deux tentatives
 * @param circuitBreakerFailureRate pourcentage d'echecs ouvrant le disjoncteur
 * @param circuitBreakerSlidingWindow taille de la fenetre glissante
 * @param circuitBreakerOpenMs    duree d'ouverture du disjoncteur
 * @param workers                 Workers connus du Master
 */
@ConfigurationProperties(prefix = "app.graph")
public record GraphProperties(
        String role,
        String workerId,
        String transport,
        PartitioningStrategy strategy,
        int partitions,
        long workerTimeoutMs,
        int maxAttempts,
        long retryBackoffMs,
        float circuitBreakerFailureRate,
        int circuitBreakerSlidingWindow,
        long circuitBreakerOpenMs,
        List<WorkerEndpoint> workers) {

    public GraphProperties {
        role = blank(role) ? "BOTH" : role.trim().toUpperCase();
        workerId = blank(workerId) ? "worker-1" : workerId.trim();
        transport = blank(transport) ? "http" : transport.trim().toLowerCase();
        strategy = strategy == null ? PartitioningStrategy.RANGE : strategy;
        partitions = partitions <= 0 ? 4 : partitions;
        workerTimeoutMs = workerTimeoutMs <= 0 ? 2_000 : workerTimeoutMs;
        maxAttempts = maxAttempts <= 0 ? 3 : maxAttempts;
        retryBackoffMs = retryBackoffMs < 0 ? 100 : retryBackoffMs;
        circuitBreakerFailureRate = circuitBreakerFailureRate <= 0 ? 50f : circuitBreakerFailureRate;
        circuitBreakerSlidingWindow = circuitBreakerSlidingWindow <= 0 ? 10 : circuitBreakerSlidingWindow;
        circuitBreakerOpenMs = circuitBreakerOpenMs <= 0 ? 5_000 : circuitBreakerOpenMs;
        workers = (workers == null || workers.isEmpty())
                ? List.of(new WorkerEndpoint("worker-1", "http://localhost:8090"))
                : List.copyOf(workers);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    public boolean inProcessTransport() {
        return "in-process".equals(transport);
    }
}
