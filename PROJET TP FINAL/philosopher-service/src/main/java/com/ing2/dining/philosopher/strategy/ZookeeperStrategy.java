package com.ing2.dining.philosopher.strategy;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.lock.LockReleaseRequest;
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
    private static final long LEASE_MS = 30_000;

    private final RestClient restClient;
    private final PhilosopherProperties properties;
    private final List<Lease> leases = new ArrayList<>();

    public ZookeeperStrategy(RestClient philosopherRestClient, PhilosopherProperties properties) {
        this.restClient = philosopherRestClient;
        this.properties = properties;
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
        return true;
    }

    @Override
    public synchronized void release(List<Integer> forks) {
        leases.forEach(this::releaseLease);
        leases.clear();
    }

    private Lease acquireOne(int forkId) {
        String lockName = "fork-" + forkId;
        try {
            LockResponse response = restClient.post()
                    .uri(properties.coordinationUrl() + "/api/locks/" + lockName + "/acquire")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LockRequest(properties.id(), properties.tokenTimeoutMs(), LEASE_MS))
                    .retrieve()
                    .body(LockResponse.class);
            if (response == null || !response.granted()) {
                return null;
            }
            return new Lease(lockName, response.leaseId());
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

    private record Lease(String lockName, String leaseId) {
    }
}
