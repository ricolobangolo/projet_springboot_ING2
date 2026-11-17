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

import com.ing2.dining.common.domain.ForkRequest;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;

/**
 * Tests du mode superviseur naive (section 2) : acquisition fourchette par fourchette.
 */
class NaiveSupervisedStrategyTest {

    private static PhilosopherProperties properties() {
        return new PhilosopherProperties(
                "P1", EatingMode.SUPERVISED_NAIVE, 5, List.of(),
                "http://monitor:8081", "http://supervisor:8082", "http://coordination:8083",
                Map.of(),
                10, 20, 10, 20, 10, 2000, 1, 10, 500, 1000, false, false);
    }

    @Test
    @DisplayName("acquisition sequentielle : F1 puis F2 accordees")
    void acquiresForksOneByOne() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        NaiveSupervisedStrategy strategy = new NaiveSupervisedStrategy(builder.build(), properties());

        // Premiere fourchette accordee
        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[1]}"))
                .andRespond(withSuccess("""
                        {"granted":true,"forkIds":[1],"deniedFork":null,"message":"ok"}""",
                        MediaType.APPLICATION_JSON));

        // Seconde fourchette accordee
        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[2]}"))
                .andRespond(withSuccess("""
                        {"granted":true,"forkIds":[2],"deniedFork":null,"message":"ok"}""",
                        MediaType.APPLICATION_JSON));

        assertThat(strategy.acquire(List.of(1, 2))).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("conserve la premiere fourchette si la seconde est refusee (faille §2)")
    void keepsFirstForkWhenSecondDenied() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        NaiveSupervisedStrategy strategy = new NaiveSupervisedStrategy(builder.build(), properties());

        // Premiere fourchette accordee
        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[1]}"))
                .andRespond(withSuccess("""
                        {"granted":true,"forkIds":[1],"deniedFork":null,"message":"ok"}""",
                        MediaType.APPLICATION_JSON));

        // Seconde fourchette refusee
        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[2]}"))
                .andRespond(withSuccess("""
                        {"granted":false,"forkIds":[],"deniedFork":2,"message":"deja detenue par P2"}""",
                        MediaType.APPLICATION_JSON));

        // Le philosophe ne peut pas manger, mais il CONSERVE F1 (faille de la section 2)
        assertThat(strategy.acquire(List.of(1, 2))).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("release fourchette par fourchette")
    void releasesForksOneByOne() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        NaiveSupervisedStrategy strategy = new NaiveSupervisedStrategy(builder.build(), properties());

        // Liberation de F1
        server.expect(requestTo("http://supervisor:8082/api/forks/release"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[1]}"))
                .andRespond(withSuccess("""
                        {"granted":true,"forkIds":[1],"deniedFork":null,"message":"liberee"}""",
                        MediaType.APPLICATION_JSON));

        // Liberation de F2
        server.expect(requestTo("http://supervisor:8082/api/forks/release"))
                .andExpect(content().json("{\"philosopherId\":\"P1\",\"forkIds\":[2]}"))
                .andRespond(withSuccess("""
                        {"granted":true,"forkIds":[2],"deniedFork":null,"message":"liberee"}""",
                        MediaType.APPLICATION_JSON));

        strategy.release(List.of(1, 2));
        server.verify();
    }

    @Test
    @DisplayName("panne du superviseur : echec graceful sans exception")
    void supervisorFailureIsHandled() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        NaiveSupervisedStrategy strategy = new NaiveSupervisedStrategy(builder.build(), properties());

        // Premiere fourchette : le superviseur est indisponible
        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andRespond(withServerError());

        assertThat(strategy.acquire(List.of(1, 2))).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("refus immediat de la premiere fourchette")
    void firstForkDenied() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        NaiveSupervisedStrategy strategy = new NaiveSupervisedStrategy(builder.build(), properties());

        // Premiere fourchette refusee
        server.expect(requestTo("http://supervisor:8082/api/forks/acquire"))
                .andRespond(withSuccess("""
                        {"granted":false,"forkIds":[],"deniedFork":1,"message":"deja detenue"}""",
                        MediaType.APPLICATION_JSON));

        assertThat(strategy.acquire(List.of(1, 2))).isFalse();
        // Aucun second appel car la premiere a echoue
        server.verify();
    }
}
