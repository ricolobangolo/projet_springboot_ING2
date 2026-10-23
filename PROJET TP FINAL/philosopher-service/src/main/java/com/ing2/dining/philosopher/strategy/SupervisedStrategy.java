package com.ing2.dining.philosopher.strategy;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.domain.ForkRequest;
import com.ing2.dining.common.domain.ForkResponse;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;

/**
 * Acces aux fourchettes via le supervisor-service (section 3).
 *
 * <p>Le philosophe demande les deux fourchettes en une seule requete. Le superviseur
 * ne verifie pas la coherence globale : il se contente d'attribuer les fourchettes
 * libres et de refuser sinon. Un refus conduit le philosophe a reessayer apres un
 * delai aleatoire (evitement de la famine par backoff).
 */
@Component
public class SupervisedStrategy implements EatingStrategy {

    private static final Logger log = LoggerFactory.getLogger(SupervisedStrategy.class);

    private final RestClient restClient;
    private final PhilosopherProperties properties;

    public SupervisedStrategy(RestClient philosopherRestClient, PhilosopherProperties properties) {
        this.restClient = philosopherRestClient;
        this.properties = properties;
    }

    @Override
    public EatingMode mode() {
        return EatingMode.SUPERVISED;
    }

    @Override
    public boolean acquire(List<Integer> forks) {
        try {
            ForkResponse response = restClient.post()
                    .uri(properties.supervisorUrl() + "/api/forks/acquire")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ForkRequest(properties.id(), forks))
                    .retrieve()
                    .body(ForkResponse.class);
            return response != null && response.granted();
        } catch (RuntimeException e) {
            log.warn("Superviseur indisponible pour {} : {}", properties.id(), e.getMessage());
            return false;
        }
    }

    @Override
    public void release(List<Integer> forks) {
        try {
            restClient.post()
                    .uri(properties.supervisorUrl() + "/api/forks/release")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ForkRequest(properties.id(), forks))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Liberation impossible aupres du superviseur pour {} : {}", properties.id(), e.getMessage());
        }
    }
}
