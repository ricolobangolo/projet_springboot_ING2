package com.ing2.dining.philosopher.config;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.clock.LamportClock;

/**
 * Infrastructure HTTP et horloge logique partagee par le philosophe.
 *
 * <p>Une seule {@link LamportClock} est utilisee par la boucle de vie et par le
 * protocole a jetons : chaque emission incremente l'horloge, chaque reception
 * applique {@code max(local, remote) + 1}. Les appels HTTP sont bornes par des
 * timeouts courts afin qu'un pair indisponible ne bloque pas indefiniment le
 * philosophe (resilience, section 4.4).
 */
@Configuration
public class PhilosopherClientConfig {

    @Bean
    public LamportClock lamportClock() {
        return new LamportClock();
    }

    @Bean
    public RestClient philosopherRestClient(PhilosopherProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.httpConnectTimeoutMs()))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(properties.httpReadTimeoutMs()));
        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }
}
