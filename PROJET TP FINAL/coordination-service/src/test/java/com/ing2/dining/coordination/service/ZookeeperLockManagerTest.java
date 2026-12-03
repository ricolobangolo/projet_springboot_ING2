package com.ing2.dining.coordination.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.RetryOneTime;
import org.apache.curator.test.TestingServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;

/**
 * Tests du backend ZooKeeper executes avec un serveur ZooKeeper en memoire
 * ({@link TestingServer}), sans Docker ni Testcontainers.
 *
 * <p>Ils valident le vrai comportement distribue : recette Curator
 * {@code InterProcessSemaphoreMutex}, exclusion mutuelle entre deux clients
 * distincts, liberation nominative par bail et expiration des baux.
 *
 * <p>Le test conteneurise {@code ZookeeperLockManagerDockerTest} reste disponible
 * pour verifier le meme contrat sur l'image de deploiement.
 */
class ZookeeperLockManagerTest {

    private static final long LEASE_MS = 30_000;

    private TestingServer server;
    private CuratorFramework firstClient;
    private CuratorFramework secondClient;
    private CuratorLockManager firstManager;
    private CuratorLockManager secondManager;

    @BeforeEach
    void setUp() throws Exception {
        server = new TestingServer();
        firstClient = newClient();
        secondClient = newClient();
        firstManager = new CuratorLockManager(firstClient);
        secondManager = new CuratorLockManager(secondClient);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (firstClient != null) {
            firstClient.close();
        }
        if (secondClient != null) {
            secondClient.close();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("ZooKeeper : acquisition, etat expose et liberation par bail")
    void acquiresAndReleasesWithRealZookeeper() {
        assertThat(firstManager.backend()).isEqualTo("zookeeper");

        LockResponse acquired = firstManager.acquire("fork-1", new LockRequest("P1", 2_000, LEASE_MS));

        assertThat(acquired.granted()).isTrue();
        assertThat(acquired.leaseId()).isNotBlank();
        assertThat(firstManager.locks())
                .singleElement()
                .satisfies(lock -> {
                    assertThat(lock.lockName()).isEqualTo("fork-1");
                    assertThat(lock.ownerId()).isEqualTo("P1");
                });

        assertThat(firstManager.release("fork-1",
                new LockReleaseRequest("P1", acquired.leaseId()))).isTrue();
        assertThat(firstManager.locks()).isEmpty();
        assertThat(firstManager.release("fork-1",
                new LockReleaseRequest("P1", acquired.leaseId()))).isFalse();
    }

    @Test
    @DisplayName("ZooKeeper : exclusion mutuelle entre deux clients distincts")
    void excludesTwoClientsOnTheSameFork() throws Exception {
        LockResponse first = firstManager.acquire("fork-2", new LockRequest("P1", 2_000, LEASE_MS));
        assertThat(first.granted()).isTrue();

        LockResponse denied = secondManager.acquire("fork-2", new LockRequest("P2", 250, LEASE_MS));
        assertThat(denied.granted()).isFalse();
        assertThat(denied.leaseId()).isNull();

        // Un detenteur qui ne presente pas le bon bail ne peut pas liberer le verrou.
        assertThat(secondManager.release("fork-2",
                new LockReleaseRequest("P2", "bail-forge"))).isFalse();

        assertThat(firstManager.release("fork-2",
                new LockReleaseRequest("P1", first.leaseId()))).isTrue();

        LockResponse second = secondManager.acquire("fork-2", new LockRequest("P2", 2_000, LEASE_MS));
        assertThat(second.granted()).isTrue();
        assertThat(second.ownerId()).isEqualTo("P2");
        secondManager.release("fork-2", new LockReleaseRequest("P2", second.leaseId()));

        LockResponse holder = firstManager.acquire("fork-reset", new LockRequest("P1", 2_000, LEASE_MS));
        assertThat(holder.granted()).isTrue();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<LockResponse> acquisition = pool.submit(() ->
                    firstManager.acquire("fork-reset", new LockRequest("P2", 2_000, LEASE_MS)));
            // Le second bail ephemeral séquentiel prouve que l'acquisition a passé
            // le verrou de cycle de vie et attend réellement le détenteur courant.
            awaitCondition(() -> participantCount("fork-reset") >= 2, 5_000);
            Future<?> reset = pool.submit(firstManager::reset);

            LockResponse concurrent = acquisition.get(5, TimeUnit.SECONDS);
            reset.get(5, TimeUnit.SECONDS);

            // reset attend l'acquisition en vol, puis libere le bail initial sans
            // effacer une nouvelle entree qui aurait acquis le mutex entre-temps.
            assertThat(concurrent.granted()).isFalse();
            assertThat(firstManager.locks()).isEmpty();
        }
        LockResponse afterReset = secondManager.acquire(
                "fork-reset", new LockRequest("P3", 1_000, LEASE_MS));
        assertThat(afterReset.granted()).isTrue();
        secondManager.release("fork-reset",
                new LockReleaseRequest("P3", afterReset.leaseId()));
    }

    @Test
    @DisplayName("ZooKeeper : le reaper libere un bail expire")
    void releasesExpiredLease() throws Exception {
        LockResponse acquired = firstManager.acquire("fork-3", new LockRequest("P1", 2_000, 50));
        assertThat(acquired.granted()).isTrue();

        Thread.sleep(200);
        firstManager.expireLeases();

        assertThat(firstManager.locks()).isEmpty();
        LockResponse other = secondManager.acquire("fork-3", new LockRequest("P2", 2_000, LEASE_MS));
        assertThat(other.granted()).isTrue();
        secondManager.release("fork-3", new LockReleaseRequest("P2", other.leaseId()));
    }

    @Test
    @DisplayName("ZooKeeper : renouvellement valide et bail invalide après perte de session")
    void renewsLeaseAndRejectsPreviousSessionAfterExpiration() throws Exception {
        LockResponse acquired = firstManager.acquire("fork-4", new LockRequest("P1", 2_000, 100));
        assertThat(acquired.granted()).isTrue();

        assertThat(firstManager.renew("fork-4",
                new LockRenewalRequest("P1", acquired.leaseId(), LEASE_MS))).isTrue();
        Thread.sleep(200);
        firstManager.expireLeases();

        assertThat(firstManager.locks()).singleElement()
                .satisfies(lock -> assertThat(lock.leaseId()).isEqualTo(acquired.leaseId()));
        assertThat(secondManager.acquire("fork-4",
                new LockRequest("P2", 100, LEASE_MS)).granted()).isFalse();
        assertThat(firstManager.release("fork-4",
                new LockReleaseRequest("P1", acquired.leaseId()))).isTrue();

        firstClient.close();
        firstClient = newClient(2_000);
        firstManager = new CuratorLockManager(firstClient);
        LockResponse previousSession = firstManager.acquire(
                "fork-lost", new LockRequest("P1", 2_000, LEASE_MS));
        assertThat(previousSession.granted()).isTrue();

        server.stop();
        Thread.sleep(3_500);
        server.restart();
        assertThat(firstClient.blockUntilConnected(10, TimeUnit.SECONDS)).isTrue();
        assertThat(secondClient.blockUntilConnected(10, TimeUnit.SECONDS)).isTrue();
        awaitCondition(() -> firstManager.locks().isEmpty(), 5_000);

        LockResponse newOwner = secondManager.acquire(
                "fork-lost", new LockRequest("P2", 2_000, LEASE_MS));
        assertThat(newOwner.granted()).isTrue();
        assertThat(firstManager.renew("fork-lost",
                new LockRenewalRequest("P1", previousSession.leaseId(), LEASE_MS))).isFalse();
        secondManager.release("fork-lost",
                new LockReleaseRequest("P2", newOwner.leaseId()));
    }

    private CuratorFramework newClient() throws InterruptedException {
        return newClient(60_000);
    }

    private CuratorFramework newClient(int sessionTimeoutMs) throws InterruptedException {
        CuratorFramework client = CuratorFrameworkFactory.builder()
                .connectString(server.getConnectString())
                .sessionTimeoutMs(sessionTimeoutMs)
                .retryPolicy(new RetryOneTime(100))
                .build();
        client.start();
        if (!client.blockUntilConnected(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Connexion au serveur ZooKeeper de test impossible");
        }
        return client;
    }

    private int participantCount(String lockName) {
        try {
            return firstClient.getChildren()
                    .forPath("/locks/" + lockName + "/leases")
                    .size();
        } catch (Exception e) {
            return 0;
        }
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMs)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
