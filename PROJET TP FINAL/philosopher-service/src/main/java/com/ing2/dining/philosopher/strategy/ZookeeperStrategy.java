package com.ing2.dining.philosopher.strategy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;

/**
 * Acces aux fourchettes par verrou distribue (section 3.4).
 *
 * <p>Chaque fourchette est protegee par un verrou nomme {@code fork-N} gere par le
 * coordination-service (ZooKeeper/Apache Curator en deploiement, backend local en
 * developpement). Le philosophe acquiert les verrous un par un, puis les libere. Si le
 * second verrou n'est pas obtenu, le premier est immediatement relache : pas d'attente
 * circulaire, donc pas d'interblocage.
 *
 * <p>Les verrous sont des baux : si un philosophe disparait sans liberer, le bail expire
 * et la fourchette redevient disponible.
 */
@Component
public class ZookeeperStrategy implements EatingStrategy {

    private static final Logger log = LoggerFactory.getLogger(ZookeeperStrategy.class);
    private static final long DEFAULT_LEASE_MS = 30_000;
    private static final long LEASE_MARGIN_MS = 10_000;
    private static final long DEFAULT_RENEWAL_INTERVAL_MS = 5_000;

    private final RestClient restClient;
    private final PhilosopherProperties properties;
    private final long renewalIntervalNanos;
    private final List<Lease> leases = new ArrayList<>();
    private boolean leasesValid;
    private long nextRenewalAtNanos;

    @Autowired
    public ZookeeperStrategy(RestClient philosopherRestClient, PhilosopherProperties properties) {
        this(philosopherRestClient, properties, DEFAULT_RENEWAL_INTERVAL_MS);
    }

    ZookeeperStrategy(RestClient philosopherRestClient, PhilosopherProperties properties,
                      long renewalIntervalMs) {
        this.restClient = philosopherRestClient;
        this.properties = properties;
        this.renewalIntervalNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(0, renewalIntervalMs));
    }

    @Override
    public EatingMode mode() {
        return EatingMode.ZOOKEEPER;
    }

    @Override
    public synchronized boolean acquire(List<Integer> forks) {
        List<Lease> acquired = new ArrayList<>();
        for (Integer forkId : forks) {
            Lease lease = acquireOne(forkId);
            if (lease == null) {
                acquired.forEach(this::releaseLease);
                return false;
            }
            acquired.add(lease);
        }
        leases.clear();
        leases.addAll(acquired);
        leasesValid = true;
        scheduleNextRenewal();
        return true;
    }

    @Override
    public synchronized boolean maintainsOwnership(List<Integer> forks) {
        if (!leasesValid || leases.size() != forks.size()) {
            return false;
        }
        if (System.nanoTime() - nextRenewalAtNanos < 0) {
            return true;
        }

        for (Lease lease : leases) {
            try {
                restClient.post()
                        .uri(properties.coordinationUrl() + "/api/locks/" + lease.lockName() + "/renew")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new LockRenewalRequest(properties.id(), lease.leaseId(), lease.leaseMs()))
                        .retrieve()
                        .toBodilessEntity();
            } catch (RuntimeException e) {
                leasesValid = false;
                log.warn("Renouvellement du bail {} impossible : {}", lease.lockName(), e.getMessage());
                return false;
            }
        }
        scheduleNextRenewal();
        return true;
    }

    @Override
    public synchronized void release(List<Integer> forks) {
        leases.forEach(this::releaseLease);
        leases.clear();
        leasesValid = false;
        nextRenewalAtNanos = 0;
    }

    private Lease acquireOne(int forkId) {
        String lockName = "fork-" + forkId;
        try {
            long requestedLeaseMs = leaseMs();
            LockResponse response = restClient.post()
                    .uri(properties.coordinationUrl() + "/api/locks/" + lockName + "/acquire")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LockRequest(properties.id(), properties.tokenTimeoutMs(), requestedLeaseMs))
                    .retrieve()
                    .body(LockResponse.class);
            if (response == null || !response.granted()) {
                return null;
            }
            return new Lease(lockName, response.leaseId(), requestedLeaseMs);
        } catch (RuntimeException e) {
            log.warn("Service de coordination indisponible pour {} : {}", properties.id(), e.getMessage());
            return null;
        }
    }

    private void releaseLease(Lease lease) {
        try {
            restClient.post()
                    .uri(properties.coordinationUrl() + "/api/locks/" + lease.lockName() + "/release")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LockReleaseRequest(properties.id(), lease.leaseId()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Liberation du verrou {} impossible : {}", lease.lockName(), e.getMessage());
        }
    }

    private long leaseMs() {
        long minimum = Math.max(LEASE_MARGIN_MS, properties.httpReadTimeoutMs());
        long required = properties.eatMaxMs() > Long.MAX_VALUE - minimum
                ? Long.MAX_VALUE
                : properties.eatMaxMs() + minimum;
        return Math.max(DEFAULT_LEASE_MS, required);
    }

    private void scheduleNextRenewal() {
        nextRenewalAtNanos = System.nanoTime() + renewalIntervalNanos;
    }

    private record Lease(String lockName, String leaseId, long leaseMs) {
    }
}
