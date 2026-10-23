package com.ing2.dining.graph.master;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.PartitioningStrategy;
import com.ing2.dining.graph.config.GraphProperties;
import com.ing2.dining.graph.config.WorkerEndpoint;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/**
 * Tests du transport HTTP du Master : succes, reprise, disjoncteur et timeout.
 *
 * <p>Un vrai serveur HTTP local (JDK) est utilise plutot qu'un mock : le transport
 * construit son propre {@code RestClient} avec des timeouts, ce qui rend le test
 * representatif du comportement en reseau.
 */
class HttpWorkerTransportTest {

    private static final String DEGREE_JSON = """
            {"taskId":"t1","workerId":"worker-1","partition":0,"degrees":{"n0":1},"durationMs":1}
            """;

    private HttpServer server;
    private int port;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("un appel nominal renvoie le resultat du Worker")
    void nominalCall() throws IOException {
        AtomicInteger degreeCalls = new AtomicInteger();
        startServer(exchange -> {
            degreeCalls.incrementAndGet();
            respond(exchange, 200, DEGREE_JSON);
        });
        HttpWorkerTransport transport = transport(3, 1_000, 10, 1_000);

        DegreeResult result = transport.degree(worker(), task());

        assertThat(result.degrees()).containsEntry("n0", 1);
        assertThat(degreeCalls).hasValue(1);
    }

    @Test
    @DisplayName("Resilience4j Retry relance les appels en echec")
    void retriesFailedCalls() throws IOException {
        AtomicInteger degreeCalls = new AtomicInteger();
        startServer(exchange -> {
            if (degreeCalls.incrementAndGet() < 3) {
                respond(exchange, 500, "{\"error\":\"temporaire\"}");
            } else {
                respond(exchange, 200, DEGREE_JSON);
            }
        });
        HttpWorkerTransport transport = transport(3, 1_000, 10, 1_000);

        DegreeResult result = transport.degree(worker(), task());

        assertThat(result.degrees()).containsEntry("n0", 1);
        assertThat(degreeCalls).hasValue(3);
    }

    @Test
    @DisplayName("le CircuitBreaker s'ouvre apres des echecs repetes et echoue rapidement")
    void circuitBreakerOpens() throws IOException {
        AtomicInteger degreeCalls = new AtomicInteger();
        startServer(exchange -> {
            degreeCalls.incrementAndGet();
            respond(exchange, 500, "{\"error\":\"indisponible\"}");
        });
        HttpWorkerTransport transport = transport(1, 1_000, 2, 5_000);

        assertThatThrownBy(() -> transport.degree(worker(), task()))
                .isInstanceOf(WorkerUnavailableException.class);
        assertThatThrownBy(() -> transport.degree(worker(), task()))
                .isInstanceOf(WorkerUnavailableException.class);

        // Troisieme appel : le disjoncteur est ouvert, aucune requete HTTP emise.
        assertThatThrownBy(() -> transport.degree(worker(), task()))
                .isInstanceOf(WorkerUnavailableException.class);

        assertThat(transport.circuitStates()).containsEntry("worker-1", "OPEN");
        assertThat(degreeCalls).hasValue(2);
    }

    @Test
    @DisplayName("un Worker trop lent declenche le timeout du Master")
    void timeoutIsEnforced() throws IOException {
        startServer(exchange -> {
            sleep(400);
            respond(exchange, 200, DEGREE_JSON);
        });
        HttpWorkerTransport transport = transport(1, 100, 10, 1_000);

        assertThatThrownBy(() -> transport.degree(worker(), task()))
                .isInstanceOf(WorkerUnavailableException.class);
    }

    @Test
    @DisplayName("ping detecte un Worker disponible")
    void pingDetectsAvailableWorker() throws IOException {
        startServer(exchange -> respond(exchange, 200, DEGREE_JSON));

        assertThat(transport(1, 500, 10, 1_000).ping(worker())).isTrue();
    }

    private HttpWorkerTransport transport(int maxAttempts, long timeoutMs, int slidingWindow, long openMs) {
        GraphProperties properties = new GraphProperties(
                "MASTER", "master", "http", PartitioningStrategy.RANGE,
                2, timeoutMs, maxAttempts, 10, 50f, slidingWindow, openMs,
                List.of(new WorkerEndpoint("worker-1", "http://127.0.0.1:" + port)));
        return new HttpWorkerTransport(RestClient.builder(), properties);
    }

    private WorkerEndpoint worker() {
        return new WorkerEndpoint("worker-1", "http://127.0.0.1:" + port);
    }

    private static DegreeTask task() {
        return new DegreeTask("t1", 0, Map.of("n0", List.of("n1")));
    }

    private void startServer(HttpHandler degreeHandler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/worker/info", exchange -> respond(exchange, 200, "{}"));
        server.createContext("/api/worker/partitions", exchange -> respond(exchange, 200, "{}"));
        server.createContext("/api/worker/degree", degreeHandler);
        server.start();
        port = server.getAddress().getPort();
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
