package com.ing2.dining.coordination.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration du service de coordination.
 *
 * @param backend        {@code local} ou {@code zookeeper}
 * @param connectString  adresse ZooKeeper (host:port)
 * @param namespace      namespace Curator (isolation des verrous)
 * @param baseSleepMs    base du backoff exponentiel de connexion
 * @param maxRetries     nombre maximal de tentatives de connexion
 * @param defaultLeaseMs duree de bail par defaut
 * @param reaperDelayMs  periode de verification des baux expires
 */
@ConfigurationProperties(prefix = "app.coordination")
public record CoordinationProperties(
        String backend,
        String connectString,
        String namespace,
        int baseSleepMs,
        int maxRetries,
        long defaultLeaseMs,
        long reaperDelayMs) {

    public CoordinationProperties {
        backend = (backend == null || backend.isBlank()) ? "local" : backend.trim().toLowerCase();
        connectString = connectString == null ? "localhost:2181" : connectString;
        namespace = namespace == null ? "dining-philosophers" : namespace;
        baseSleepMs = baseSleepMs <= 0 ? 1_000 : baseSleepMs;
        maxRetries = maxRetries <= 0 ? 3 : maxRetries;
        defaultLeaseMs = defaultLeaseMs <= 0 ? 30_000 : defaultLeaseMs;
        reaperDelayMs = reaperDelayMs <= 0 ? 1_000 : reaperDelayMs;
    }

    public boolean zookeeper() {
        return "zookeeper".equals(backend);
    }
}
