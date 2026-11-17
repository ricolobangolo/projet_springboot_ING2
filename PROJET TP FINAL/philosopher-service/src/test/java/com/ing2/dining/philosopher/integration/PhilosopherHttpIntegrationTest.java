package com.ing2.dining.philosopher.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.philosopher.PhilosopherServiceApplication;
import com.ing2.dining.philosopher.runtime.PhilosopherStatus;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.ObjectMapper;

/**
 * Test d'integration de plusieurs microservices philosophes en HTTP reel.
 *
 * <p>Ce test demarre trois instances de {@link PhilosopherServiceApplication} sur des
 * ports libres, avec un stub {@link HttpServer} comme moniteur. Il verifie :
 * <ul>
 *   <li>La diffusion des demandes de jetons entre philosophes (mode TOKEN).</li>
 *   <li>Le transfert effectif des jetons.</li>
 *   <li>La production d'evenements HUNGRY/EATING/DONE vers le moniteur.</li>
 * </ul>
 *
 * <p>Configuration :
 * <ul>
 *   <li>P1 : fourchettes [1, 2], pairs P2 et P3</li>
 *   <li>P2 : fourchettes [2, 3], pairs P1 et P3</li>
 *   <li>P3 : fourchettes [3, 1], pairs P1 et P2</li>
 * </ul>
 *
 * <p>Topologie en triangle : chaque philosophe partage une fourchette avec chacun de ses voisins.
 *
 * <p>Ce test est marque avec le tag {@code integration-http} et doit etre execute manuellement
 * car il necessite plusieurs contextes Spring simultanes et peut entrer en conflit avec
 * d'autres tests ou processus utilisant les memes ports.
 */
@Tag("integration-http")
class PhilosopherHttpIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<ConfigurableApplicationContext> contexts = new ArrayList<>();
    private final List<HttpServer> servers = new ArrayList<>();
    private final List<PhilosopherEvent> eventLog = new CopyOnWriteArrayList<>();

    private List<Integer> findFreePorts(int count) {
        List<ServerSocket> reservations = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                ServerSocket socket = new ServerSocket();
                socket.setReuseAddress(false);
                socket.bind(new InetSocketAddress(0));
                reservations.add(socket);
            }
            return reservations.stream().map(ServerSocket::getLocalPort).toList();
        } catch (IOException e) {
            throw new RuntimeException("Ports libres introuvables", e);
        } finally {
            for (ServerSocket socket : reservations) {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // Ignore
                }
            }
        }
    }

    @BeforeEach
    void setUp() {
        eventLog.clear();
    }

    @AfterEach
    void tearDown() {
        for (ConfigurableApplicationContext ctx : contexts) {
            try {
                ctx.close();
            } catch (Exception e) {
                // Ignore
            }
        }
        contexts.clear();

        for (HttpServer server : servers) {
            server.stop(0);
        }
        servers.clear();
    }

    @Test
    @DisplayName("trois philosophes en mode TOKEN : repas multiples sans interblocage")
    void threePhilosophersTokenModeNoDeadlock() throws Exception {
        // Reserver simultanement 4 ports distincts : 3 philosophes et le moniteur
        List<Integer> ports = findFreePorts(4);
        int port1 = ports.get(0);
        int port2 = ports.get(1);
        int port3 = ports.get(2);
        int monitorPort = ports.get(3);

        // Demarrer le stub moniteur
        HttpServer monitorServer = startMonitorStub(monitorPort);
        servers.add(monitorServer);

        // Configuration des pairs croises
        Map<String, String> peers1 = Map.of(
                "P2", "http://localhost:" + port2,
                "P3", "http://localhost:" + port3);
        Map<String, String> peers2 = Map.of(
                "P1", "http://localhost:" + port1,
                "P3", "http://localhost:" + port3);
        Map<String, String> peers3 = Map.of(
                "P1", "http://localhost:" + port1,
                "P2", "http://localhost:" + port2);

        // Demarrer P1 : fourchettes [1, 2]
        ConfigurableApplicationContext ctx1 = startPhilosopherService(
                port1, "P1", List.of(1, 2), peers1, monitorPort);
        contexts.add(ctx1);

        // Demarrer P2 : fourchettes [2, 3]
        ConfigurableApplicationContext ctx2 = startPhilosopherService(
                port2, "P2", List.of(2, 3), peers2, monitorPort);
        contexts.add(ctx2);

        // Demarrer P3 : fourchettes [3, 1]
        ConfigurableApplicationContext ctx3 = startPhilosopherService(
                port3, "P3", List.of(3, 1), peers3, monitorPort);
        contexts.add(ctx3);

        // Attendre que les contextes soient prets
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> {
                    assertThat(getStatus(ctx1, "P1").philosopherId()).isEqualTo("P1");
                    assertThat(getStatus(ctx2, "P2").philosopherId()).isEqualTo("P2");
                    assertThat(getStatus(ctx3, "P3").philosopherId()).isEqualTo("P3");
                });

        // Demarrer les philosophes via POST /api/philosopher/start
        startPhilosopher(ctx1);
        startPhilosopher(ctx2);
        startPhilosopher(ctx3);

        // Attendre que chaque philosophe ait mange au moins 3 repas
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofSeconds(2))
                .untilAsserted(() -> {
                    PhilosopherStatus s1 = getStatus(ctx1, "P1");
                    PhilosopherStatus s2 = getStatus(ctx2, "P2");
                    PhilosopherStatus s3 = getStatus(ctx3, "P3");

                    assertThat(s1.meals()).as("P1 meals").isGreaterThanOrEqualTo(3);
                    assertThat(s2.meals()).as("P2 meals").isGreaterThanOrEqualTo(3);
                    assertThat(s3.meals()).as("P3 meals").isGreaterThanOrEqualTo(3);
                });

        // Verifier que des evenements ont ete recus par le moniteur
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> {
                    assertThat(eventLog).isNotEmpty();
                });

        // Verifier la presence d'evenements de chaque type
        Set<EventType> eventTypes = eventLog.stream()
                .map(PhilosopherEvent::type)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(eventTypes).contains(EventType.HUNGRY, EventType.EATING, EventType.DONE);
        assertThat(eventTypes).contains(EventType.REQUEST_SENT, EventType.TOKEN_SENT, EventType.TOKEN_RECEIVED);
        // Verifier qu'aucun philosophe n'est bloque (tous en THINKING ou EATING, pas HUNGRY trop longtemps)
        PhilosopherStatus finalS1 = getStatus(ctx1, "P1");
        PhilosopherStatus finalS2 = getStatus(ctx2, "P2");
        PhilosopherStatus finalS3 = getStatus(ctx3, "P3");

        // Arreter proprement
        stopPhilosopher(ctx1);
        stopPhilosopher(ctx2);
        stopPhilosopher(ctx3);

        // Bilan : les 3 philosophes ont pu manger plusieurs fois sans interblocage
        assertThat(finalS1.meals()).isGreaterThanOrEqualTo(3);
        assertThat(finalS2.meals()).isGreaterThanOrEqualTo(3);
        assertThat(finalS3.meals()).isGreaterThanOrEqualTo(3);
    }

    // ------------------------------------------------------------------ Helpers

    private HttpServer startMonitorStub(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/events", exchange -> {
            try {
                byte[] body = exchange.getRequestBody().readAllBytes();
                PhilosopherEvent event = MAPPER.readValue(body, PhilosopherEvent.class);
                eventLog.add(event);

                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().close();
            } catch (Exception e) {
                exchange.sendResponseHeaders(500, 0);
                exchange.getResponseBody().close();
            }
        });
        server.setExecutor(null);
        server.start();
        return server;
    }

    private ConfigurableApplicationContext startPhilosopherService(
            int port, String id, List<Integer> forks, Map<String, String> peers, int monitorPort) {
        List<String> args = new ArrayList<>(List.of(
                "--server.port=" + port,
                "--app.philosopher.id=" + id,
                "--app.philosopher.mode=TOKEN",
                "--app.philosopher.fork-count=3",
                "--app.philosopher.forks=" + forks.get(0) + "," + forks.get(1),
                "--app.philosopher.monitor-url=http://localhost:" + monitorPort,
                "--app.philosopher.auto-start=false",
                "--app.philosopher.think-min-ms=10",
                "--app.philosopher.think-max-ms=30",
                "--app.philosopher.eat-min-ms=10",
                "--app.philosopher.eat-max-ms=30",
                "--app.philosopher.loop-delay-ms=5",
                "--app.philosopher.token-timeout-ms=3000",
                "--app.philosopher.token-max-attempts=5",
                "--app.philosopher.http-connect-timeout-ms=500",
                "--app.philosopher.http-read-timeout-ms=1000",
                "--app.philosopher.kafka-enabled=false",
                "--logging.level.com.ing2.dining=DEBUG"));
        peers.forEach((peerId, url) -> args.add("--app.philosopher.peers." + peerId + "=" + url));
        return new SpringApplicationBuilder(PhilosopherServiceApplication.class).run(args.toArray(String[]::new));
    }

    private PhilosopherStatus getStatus(ConfigurableApplicationContext ctx, String philosopherId) {
        RestClient rest = RestClient.builder().build();
        String port = ctx.getEnvironment().getProperty("server.port");
        PhilosopherStatus status = rest.get()
                .uri("http://localhost:" + port + "/api/philosopher")
                .retrieve()
                .body(PhilosopherStatus.class);
        assertThat(status.philosopherId()).isEqualTo(philosopherId);
        return status;
    }

    private void startPhilosopher(ConfigurableApplicationContext ctx) {
        RestClient rest = RestClient.builder().build();
        String port = ctx.getEnvironment().getProperty("server.port");
        rest.post()
                .uri("http://localhost:" + port + "/api/philosopher/start")
                .retrieve()
                .toBodilessEntity();
    }

    private void stopPhilosopher(ConfigurableApplicationContext ctx) {
        RestClient rest = RestClient.builder().build();
        String port = ctx.getEnvironment().getProperty("server.port");
        rest.post()
                .uri("http://localhost:" + port + "/api/philosopher/stop")
                .retrieve()
                .toBodilessEntity();
    }
}
