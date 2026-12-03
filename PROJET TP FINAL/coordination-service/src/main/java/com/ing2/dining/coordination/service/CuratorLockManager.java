package com.ing2.dining.coordination.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessSemaphoreMutex;
import org.apache.curator.framework.state.ConnectionState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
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
    private final ReentrantReadWriteLock lifecycle = new ReentrantReadWriteLock(true);
    private final AtomicLong sessionEpoch = new AtomicLong();
    private volatile boolean connectionAvailable;

    public CuratorLockManager(CuratorFramework curatorFramework) {
        this.client = curatorFramework;
        this.connectionAvailable = client.getZookeeperClient().isConnected();
        client.getConnectionStateListenable().addListener((ignored, state) -> onConnectionState(state));
    }

    @Override
    public LockResponse acquire(String lockName, LockRequest request) {
        Lock operation = lifecycle.readLock();
        operation.lock();
        try {
            if (!connectionAvailable) {
                return LockResponse.denied(lockName, request.ownerId(), "ZooKeeper indisponible");
            }
            long acquisitionEpoch = sessionEpoch.get();
            InterProcessSemaphoreMutex mutex = mutexes.computeIfAbsent(
                    lockName, name -> new InterProcessSemaphoreMutex(client, "/locks/" + name));
            boolean acquired = mutex.acquire(request.timeoutMs(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                return LockResponse.denied(lockName, request.ownerId(), "verrou deja detenu (ZooKeeper)");
            }
            String leaseId = UUID.randomUUID().toString();
            Instant now = Instant.now();
            Lease lease = new Lease(lockName, leaseId, request.ownerId(), now,
                    now.plusMillis(request.leaseMs()), acquisitionEpoch, mutex);
            leases.put(lockName, lease);
            if (!connectionAvailable || acquisitionEpoch != sessionEpoch.get()
                    || !mutex.isAcquiredInThisProcess()) {
                if (mutex.isAcquiredInThisProcess()) {
                    releaseLease(lease);
                } else {
                    leases.remove(lockName, lease);
                }
                return LockResponse.denied(lockName, request.ownerId(), "session ZooKeeper perdue");
            }
            return LockResponse.granted(lockName, leaseId, request.ownerId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return LockResponse.denied(lockName, request.ownerId(), "attente interrompue");
        } catch (Exception e) {
            log.warn("Acquisition du verrou {} impossible : {}", lockName, e.getMessage());
            return LockResponse.denied(lockName, request.ownerId(), "ZooKeeper indisponible");
        } finally {
            operation.unlock();
        }
    }

    @Override
    public boolean release(String lockName, LockReleaseRequest request) {
        Lock operation = lifecycle.readLock();
        operation.lock();
        try {
            while (true) {
                Lease lease = leases.get(lockName);
                if (lease == null) {
                    return false;
                }
                synchronized (lease) {
                    if (leases.get(lockName) != lease) {
                        continue;
                    }
                    if (!Objects.equals(lease.leaseId(), request.leaseId())
                            || !Objects.equals(lease.ownerId(), request.ownerId())) {
                        return false;
                    }
                    return releaseLeaseLocked(lease);
                }
            }
        } finally {
            operation.unlock();
        }
    }

    @Override
    public boolean renew(String lockName, LockRenewalRequest request) {
        Lock operation = lifecycle.readLock();
        operation.lock();
        try {
            while (true) {
                Lease lease = leases.get(lockName);
                if (lease == null) {
                    return false;
                }
                synchronized (lease) {
                    if (leases.get(lockName) != lease) {
                        continue;
                    }
                    if (!Objects.equals(lease.leaseId(), request.leaseId())
                            || !Objects.equals(lease.ownerId(), request.ownerId())) {
                        return false;
                    }
                    if (!connectionAvailable || lease.sessionEpoch() != sessionEpoch.get()) {
                        return false;
                    }
                    if (!lease.mutex().isAcquiredInThisProcess()) {
                        leases.remove(lockName, lease);
                        return false;
                    }
                    Instant now = Instant.now();
                    if (!lease.expiresAt().isAfter(now)) {
                        log.warn("Renouvellement refuse pour le bail expire du verrou {}", lockName);
                        releaseLeaseLocked(lease);
                        return false;
                    }
                    Lease renewed = new Lease(lease.lockName(), lease.leaseId(), lease.ownerId(),
                            lease.acquiredAt(), now.plusMillis(request.leaseMs()),
                            lease.sessionEpoch(), lease.mutex());
                    if (!leases.replace(lockName, lease, renewed)) {
                        continue;
                    }
                    return connectionAvailable && lease.sessionEpoch() == sessionEpoch.get()
                            && lease.mutex().isAcquiredInThisProcess();
                }
            }
        } finally {
            operation.unlock();
        }
    }

    @Override
    public List<LockState> locks() {
        Lock operation = lifecycle.readLock();
        operation.lock();
        try {
            return leases.values().stream()
                    .sorted((a, b) -> a.lockName().compareTo(b.lockName()))
                    .map(lease -> new LockState(lease.lockName(), lease.ownerId(), lease.leaseId(),
                            lease.acquiredAt(), lease.expiresAt()))
                    .toList();
        } finally {
            operation.unlock();
        }
    }

    @Override
    public void reset() {
        Lock operation = lifecycle.writeLock();
        operation.lock();
        try {
            for (Lease lease : List.copyOf(leases.values())) {
                releaseLease(lease);
            }
        } finally {
            operation.unlock();
        }
    }

    @Override
    public String backend() {
        return "zookeeper";
    }

    /** Libere les verrous dont le bail est expire. */
    @Scheduled(fixedDelayString = "${app.coordination.reaper-delay-ms:1000}")
    public void expireLeases() {
        Lock operation = lifecycle.readLock();
        operation.lock();
        try {
            Instant now = Instant.now();
            leases.values().stream()
                    .filter(lease -> !lease.expiresAt().isAfter(now))
                    .toList()
                    .forEach(lease -> {
                        log.warn("Bail expire : verrou {} libere (detenteur {})",
                                lease.lockName(), lease.ownerId());
                        releaseLease(lease);
                    });
        } finally {
            operation.unlock();
        }
    }

    private void onConnectionState(ConnectionState state) {
        switch (state) {
            case CONNECTED, RECONNECTED -> connectionAvailable = true;
            case SUSPENDED, READ_ONLY -> connectionAvailable = false;
            case LOST -> {
                connectionAvailable = false;
                sessionEpoch.incrementAndGet();
                invalidateLeasesAfterSessionLoss();
            }
        }
    }

    /**
     * Une session perdue invalide tous les propriétaires mémorisés : les verrous
     * éphémères ont pu être attribués à un autre client et ne doivent plus être
     * renouvelables depuis ce processus.
     */
    private void invalidateLeasesAfterSessionLoss() {
        // Ne pas attendre le verrou de cycle de vie depuis le callback Curator :
        // une acquisition en cours peut elle-même attendre un signal de ce listener.
        // La map concurrente et l'époque invalident immédiatement tous les baux ;
        // acquire/renew vérifient l'époque avant de confirmer leur résultat.
        leases.clear();
    }

    private boolean releaseLease(Lease lease) {
        synchronized (lease) {
            return releaseLeaseLocked(lease);
        }
    }

    private boolean releaseLeaseLocked(Lease lease) {
        if (leases.get(lease.lockName()) != lease || !connectionAvailable) {
            return false;
        }
        try {
            if (lease.mutex().isAcquiredInThisProcess()) {
                lease.mutex().release();
            }
            leases.remove(lease.lockName(), lease);
            return true;
        } catch (Exception e) {
            log.warn("Liberation du verrou {} impossible : {}", lease.lockName(), e.getMessage());
            return false;
        }
    }

    private record Lease(String lockName, String leaseId, String ownerId,
                         Instant acquiredAt, Instant expiresAt, long sessionEpoch,
                         InterProcessSemaphoreMutex mutex) {
    }
}
