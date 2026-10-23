package com.ing2.dining.coordination.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessSemaphoreMutex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.common.lock.LockState;

/**
 * Backend ZooKeeper du service de coordination (section 3.4).
 *
 * <p>Chaque fourchette est protegee par un {@link InterProcessSemaphoreMutex} Curator,
 * c'est-a-dire un verrou distribue non reentrant. Ce choix est important dans un
 * serveur HTTP : contrairement a {@code InterProcessMutex}, un verrou non reentrant
 * peut etre libere par un thread different de celui qui l'a acquis (les requetes
 * d'acquisition et de liberation peuvent arriver sur des threads distincts).
 *
 * <p>Un bail est associe a chaque acquisition. Un reaper planifie libere les baux
 * expires, ce qui couvre le cas ou un philosophe disparait sans rendre la fourchette.
 * Si la session ZooKeeper expire, Curator libere de lui-meme les verrous ephemeres.
 */
@Component
@ConditionalOnProperty(name = "app.coordination.backend", havingValue = "zookeeper")
public class CuratorLockManager implements DistributedLockManager {

    private static final Logger log = LoggerFactory.getLogger(CuratorLockManager.class);

    private final CuratorFramework client;
    private final Map<String, InterProcessSemaphoreMutex> mutexes = new ConcurrentHashMap<>();
    private final Map<String, Lease> leases = new ConcurrentHashMap<>();

    public CuratorLockManager(CuratorFramework curatorFramework) {
        this.client = curatorFramework;
    }

    @Override
    public LockResponse acquire(String lockName, LockRequest request) {
        InterProcessSemaphoreMutex mutex = mutexes.computeIfAbsent(
                lockName, name -> new InterProcessSemaphoreMutex(client, "/locks/" + name));
        try {
            boolean acquired = mutex.acquire(request.timeoutMs(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                return LockResponse.denied(lockName, request.ownerId(), "verrou deja detenu (ZooKeeper)");
            }
            String leaseId = UUID.randomUUID().toString();
            Instant now = Instant.now();
            leases.put(lockName, new Lease(lockName, leaseId, request.ownerId(), now,
                    now.plusMillis(request.leaseMs()), mutex));
            return LockResponse.granted(lockName, leaseId, request.ownerId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return LockResponse.denied(lockName, request.ownerId(), "attente interrompue");
        } catch (Exception e) {
            log.warn("Acquisition du verrou {} impossible : {}", lockName, e.getMessage());
            return LockResponse.denied(lockName, request.ownerId(), "ZooKeeper indisponible");
        }
    }

    @Override
    public boolean release(String lockName, LockReleaseRequest request) {
        Lease lease = leases.get(lockName);
        if (lease == null) {
            return false;
        }
        if (!Objects.equals(lease.leaseId(), request.leaseId())
                || !Objects.equals(lease.ownerId(), request.ownerId())) {
            return false;
        }
        return releaseLease(lease);
    }

    @Override
    public List<LockState> locks() {
        return leases.values().stream()
                .sorted((a, b) -> a.lockName().compareTo(b.lockName()))
                .map(lease -> new LockState(lease.lockName(), lease.ownerId(), lease.leaseId(),
                        lease.acquiredAt(), lease.expiresAt()))
                .toList();
    }

    @Override
    public void reset() {
        leases.values().forEach(this::releaseLease);
        leases.clear();
    }

    @Override
    public String backend() {
        return "zookeeper";
    }

    /** Libere les verrous dont le bail est expire. */
    @Scheduled(fixedDelayString = "${app.coordination.reaper-delay-ms:1000}")
    public void expireLeases() {
        Instant now = Instant.now();
        leases.values().stream()
                .filter(lease -> !lease.expiresAt().isAfter(now))
                .toList()
                .forEach(lease -> {
                    log.warn("Bail expire : verrou {} libere (detenteur {})",
                            lease.lockName(), lease.ownerId());
                    releaseLease(lease);
                });
    }

    private boolean releaseLease(Lease lease) {
        try {
            if (lease.mutex().isAcquiredInThisProcess()) {
                lease.mutex().release();
            }
            leases.remove(lease.lockName(), lease);
            return true;
        } catch (Exception e) {
            log.warn("Liberation du verrou {} impossible : {}", lease.lockName(), e.getMessage());
            leases.remove(lease.lockName(), lease);
            return false;
        }
    }

    private record Lease(String lockName, String leaseId, String ownerId,
                         Instant acquiredAt, Instant expiresAt,
                         InterProcessSemaphoreMutex mutex) {
    }
}
