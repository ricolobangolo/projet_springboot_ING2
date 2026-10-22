package com.ing2.dining.coordination.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.RetryOneTime;
import org.apache.curator.test.TestingServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.lock.LockReleaseRequest;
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
    void excludesTwoClientsOnTheSameFork() {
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

    private CuratorFramework newClient() throws InterruptedException {
        CuratorFramework client = CuratorFrameworkFactory.builder()
                .connectString(server.getConnectString())
                .retryPolicy(new RetryOneTime(100))
                .build();
        client.start();
        if (!client.blockUntilConnected(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Connexion au serveur ZooKeeper de test impossible");
        }
        return client;
    }
}
