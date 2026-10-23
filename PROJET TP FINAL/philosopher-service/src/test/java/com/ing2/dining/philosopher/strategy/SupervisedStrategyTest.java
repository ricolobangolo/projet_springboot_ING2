package com.ing2.dining.philosopher.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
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

class SupervisedStrategyTest {

    private static PhilosopherProperties properties() {
        return new PhilosopherProperties(
                "P1", EatingMode.SUPERVISED, 5, List.of(),
                "http://monitor:8081", "http://supervisor:8082", "http://coordination:8083",
                Map.of(),
                10, 20, 10, 20, 10, 2000, 1, 10, 500, 1000, false, false);
    }

    @Test
    @DisplayName("un accord du superviseur autorise le repas")
    void grantedBySupervisor() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SupervisedStrategy strategy = new SupervisedStrategy(builder.build(), properties());

        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[1,2]}"))
                .andRespond(withSuccess("""
                        {"granted":true,"forkIds":[1,2],"deniedFork":null,"message":"ok"}""",
                        MediaType.APPLICATION_JSON));

        assertThat(strategy.acquire(List.of(1, 2))).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("un refus du superviseur ne permet pas de manger")
    void deniedBySupervisor() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SupervisedStrategy strategy = new SupervisedStrategy(builder.build(), properties());

        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andRespond(withSuccess("""
                        {"granted":false,"forkIds":[],"deniedFork":2,"message":"deja prise"}""",
                        MediaType.APPLICATION_JSON));

        assertThat(strategy.acquire(List.of(1, 2))).isFalse();
    }

    @Test
    @DisplayName("une panne du superviseur est toleree (refus, pas d'exception)")
    void supervisorFailureIsHandled() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SupervisedStrategy strategy = new SupervisedStrategy(builder.build(), properties());

        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andRespond(withServerError());

        assertThat(strategy.acquire(List.of(1, 2))).isFalse();
    }
}
