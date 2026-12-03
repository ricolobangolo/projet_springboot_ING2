package com.ing2.dining.philosopher.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;

class ZookeeperStrategyTest {

    private static PhilosopherProperties properties() {
        return properties(20);
    }

    private static PhilosopherProperties properties(long eatMaxMs) {
        return new PhilosopherProperties(
                "P1", EatingMode.ZOOKEEPER, 5, List.of(),
                "http://monitor:8081", "http://supervisor:8082", "http://coordination:8083",
                Map.of(),
                10, 20, 10, eatMaxMs, 10, 2000, 1, 10, 500, 1000, false, false);
    }

    @Test
    @DisplayName("les verrous sont acquis puis liberes avec le bon bail")
    void acquiresAndReleasesLeases() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ZookeeperStrategy strategy = new ZookeeperStrategy(builder.build(), properties(45_000));

        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/acquire"))
                .andExpect(content().json("""
                        {"ownerId":"P1","timeoutMs":2000,"leaseMs":55000}"""))
                .andRespond(withSuccess("""
                        {"granted":true,"lockName":"fork-1","leaseId":"lease-1",
                         "ownerId":"P1","message":"ok"}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://coordination:8083/api/locks/fork-2/acquire"))
                .andExpect(content().json("""
                        {"ownerId":"P1","timeoutMs":2000,"leaseMs":55000}"""))
                .andRespond(withSuccess("""
                        {"granted":true,"lockName":"fork-2","leaseId":"lease-2",
                         "ownerId":"P1","message":"ok"}""", MediaType.APPLICATION_JSON));

        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/release"))
                .andExpect(content().json("""
                        {"ownerId":"P1","leaseId":"lease-1"}"""))
                .andRespond(withSuccess());
        server.expect(requestTo("http://coordination:8083/api/locks/fork-2/release"))
                .andExpect(content().json("""
                        {"ownerId":"P1","leaseId":"lease-2"}"""))
                .andRespond(withSuccess());

        assertThat(strategy.acquire(List.of(1, 2))).isTrue();
        strategy.release(List.of(1, 2));
        server.verify();
    }

    @Test
    @DisplayName("si le second verrou est refuse, le premier est libere")
    void releasesFirstLeaseWhenSecondIsDenied() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ZookeeperStrategy strategy = new ZookeeperStrategy(builder.build(), properties());

        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/acquire"))
                .andRespond(withSuccess("""
                        {"granted":true,"lockName":"fork-1","leaseId":"lease-1",
                         "ownerId":"P1","message":"ok"}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://coordination:8083/api/locks/fork-2/acquire"))
                .andRespond(withSuccess("""
                        {"granted":false,"lockName":"fork-2","leaseId":null,
                         "ownerId":"P1","message":"deja pris"}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/release"))
                .andExpect(content().json("""
                        {"ownerId":"P1","leaseId":"lease-1"}"""))
                .andRespond(withSuccess());

        assertThat(strategy.acquire(List.of(1, 2))).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("les baux sont renouveles avant de continuer un repas long")
    void renewsLeasesWhileOwned() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ZookeeperStrategy strategy = new ZookeeperStrategy(builder.build(), properties(), 0);

        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/acquire"))
                .andRespond(withSuccess("""
                        {"granted":true,"lockName":"fork-1","leaseId":"lease-1",
                         "ownerId":"P1","message":"ok"}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://coordination:8083/api/locks/fork-2/acquire"))
                .andRespond(withSuccess("""
                        {"granted":true,"lockName":"fork-2","leaseId":"lease-2",
                         "ownerId":"P1","message":"ok"}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/renew"))
                .andExpect(content().json("""
                        {"ownerId":"P1","leaseId":"lease-1","leaseMs":30000}"""))
                .andRespond(withSuccess());
        server.expect(requestTo("http://coordination:8083/api/locks/fork-2/renew"))
                .andExpect(content().json("""
                        {"ownerId":"P1","leaseId":"lease-2","leaseMs":30000}"""))
                .andRespond(withSuccess());
        server.expect(requestTo("http://coordination:8083/api/locks/fork-1/release"))
                .andRespond(withSuccess());
        server.expect(requestTo("http://coordination:8083/api/locks/fork-2/release"))
                .andRespond(withSuccess());

        assertThat(strategy.acquire(List.of(1, 2))).isTrue();
        assertThat(strategy.maintainsOwnership(List.of(1, 2))).isTrue();
        strategy.release(List.of(1, 2));
        server.verify();
    }
}
