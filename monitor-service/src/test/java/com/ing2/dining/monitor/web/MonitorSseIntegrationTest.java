package com.ing2.dining.monitor.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;

import com.ing2.dining.monitor.MonitorServiceApplication;
import com.ing2.dining.monitor.service.EventBroadcaster;

/**
 * Test d'integration de bout en bout du flux temps reel (SSE).
 *
 * <p>Le serveur est reellement demarre sur un port aleatoire : le test ouvre la
 * connexion {@code /api/events/stream}, puis publie un evenement par HTTP et verifie
 * qu'il est effectivement pousse au client, ce qui valide la chaine complete
 * ingest -> magasin -> diffusion.
 */
@SpringBootTest(classes = MonitorServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MonitorSseIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private EventBroadcaster broadcaster;

    @Test
    @DisplayName("un evenement ingere est diffuse en temps reel aux abonnes SSE")
    void eventIsStreamed() throws Exception {
        BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

        try {
            HttpRequest streamRequest = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + port + "/api/events/stream"))
                    .header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE)
                    .GET()
                    .build();

            client.sendAsync(streamRequest, HttpResponse.BodyHandlers.ofLines())
                    .thenAccept(response -> response.body().forEach(lines::add));

            assertThat(lines.poll(10, TimeUnit.SECONDS)).isEqualTo("event:connected");

            String payload = """
                    {"eventId":"sse-1","philosopherId":"P1","type":"EATING","lamportClock":7,
                     "wallClock":"2026-01-01T10:00:00Z","forks":[1,2],"details":"test sse"}""";

            HttpResponse<String> ingest = client.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/events"))
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .POST(HttpRequest.BodyPublishers.ofString(payload))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());

            assertThat(ingest.statusCode()).isEqualTo(202);

            // Le flux commence par l'evenement technique "connected" : on attend
            // specifiquement l'evenement metier publie juste apres l'ingestion.
            String eventName = null;
            String eventData = null;
            long deadline = System.currentTimeMillis() + 10_000;
            while (System.currentTimeMillis() < deadline && eventData == null) {
                String line = lines.poll(1, TimeUnit.SECONDS);
                if (line == null) {
                    continue;
                }
                if (line.startsWith("event:")) {
                    eventName = line.substring("event:".length());
                } else if (line.startsWith("data:")) {
                    String data = line.substring("data:".length());
                    if (data.contains("sse-1")) {
                        eventData = data;
                    }
                }
            }

            assertThat(eventName).isEqualTo("event");
            assertThat(eventData).contains("\"eventId\":\"sse-1\"").contains("\"philosopherId\":\"P1\"");
        } finally {
            // Ferme le flux SSE cote serveur, puis les threads internes du client HTTP,
            // sinon le fork Surefire attend la fin des threads non-daemon.
            broadcaster.close();
            client.shutdownNow();
            client.awaitTermination(Duration.ofSeconds(5));
        }
    }
}
