package com.ing2.dining.coordination.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.coordination.CoordinationServiceApplication;

/**
 * Test d'integration du backend ZooKeeper avec Testcontainers.
 *
 * <p>Necessite Docker. Exclu par defaut par le tag {@code docker} ; pour l'executer :
 * <pre>mvn -pl coordination-service test -Dexcluded.groups=</pre>
 */
@Tag("docker")
@SpringBootTest(classes = CoordinationServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ZookeeperLockManagerDockerTest {

    private static final int ZOOKEEPER_PORT = 2181;

    private static final GenericContainer<?> ZOOKEEPER =
            new GenericContainer<>(DockerImageName.parse("zookeeper:3.9.2"))
                    .withExposedPorts(ZOOKEEPER_PORT);

    @DynamicPropertySource
    static void zookeeperProperties(DynamicPropertyRegistry registry) {
        if (!ZOOKEEPER.isRunning()) {
            ZOOKEEPER.start();
        }
        registry.add("app.coordination.backend", () -> "zookeeper");
        registry.add("app.coordination.connect-string",
                () -> ZOOKEEPER.getHost() + ":" + ZOOKEEPER.getMappedPort(ZOOKEEPER_PORT));
    }

    @Autowired
    private DistributedLockManager lockManager;

    @Test
    @DisplayName("ZooKeeper : acquisition, exclusion mutuelle et liberation")
    void acquiresAndReleasesWithZookeeper() {
        assertThat(lockManager.backend()).isEqualTo("zookeeper");

        LockResponse first = lockManager.acquire("fork-1", new LockRequest("P1", 2000, 30_000));
        assertThat(first.granted()).isTrue();

        LockResponse second = lockManager.acquire("fork-1", new LockRequest("P2", 200, 30_000));
        assertThat(second.granted()).isFalse();

        assertThat(lockManager.release("fork-1",
                new LockReleaseRequest("P1", first.leaseId()))).isTrue();

        LockResponse third = lockManager.acquire("fork-1", new LockRequest("P2", 2000, 30_000));
        assertThat(third.granted()).isTrue();
        lockManager.release("fork-1", new LockReleaseRequest("P2", third.leaseId()));
    }
}
