package com.ing2.dining.philosopher.strategy;

import java.util.ArrayList;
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
 * Acces aux fourchettes via le supervisor-service en mode "naif" (section 2).
 *
 * <p>Ce mode reproduit fidelement la faille decrite dans l'enonce :
 * <ul>
 *   <li>Le philosophe demande une premiere fourchette (F1).</li>
 *   <li>Si F1 est accordee, il demande la seconde (F2).</li>
 *   <li>Si F2 est refusee, il <strong>conserve F1</strong> et reessaie plus tard.</li>
 *   <li>Cette retention partielle peut conduire a un interblocage : P1 tient F1 et attend F2,
 *       tandis que P2 tient F2 et attend F1.</li>
 * </ul>
 *
 * <p>Contrairement a {@link SupervisedStrategy} qui demande les deux fourchettes en une
 * seule requete atomique, ce mode fait deux appels HTTP separes. Le superviseur traite
 * chaque requete independamment, sans controle global de coherence.
 *
 * <p>Mode opt-in pour demonstration et tests pedagogiques. Non utilise en production.
 */
@Component
public class NaiveSupervisedStrategy implements EatingStrategy {

    private static final Logger log = LoggerFactory.getLogger(NaiveSupervisedStrategy.class);

    private final RestClient restClient;
    private final PhilosopherProperties properties;

    public NaiveSupervisedStrategy(RestClient philosopherRestClient, PhilosopherProperties properties) {
        this.restClient = philosopherRestClient;
        this.properties = properties;
    }

    @Override
    public EatingMode mode() {
        return EatingMode.SUPERVISED_NAIVE;
    }

    /**
     * Tente d'obtenir les fourchettes une par une (section 2).
     *
     * <p>Si la premiere fourchette est obtenue mais la seconde est refusee, la premiere
     * est conservee (comportement naif menant a l'interblocage). Le philosophe devra
     * reessayer ulterieurement avec la meme strategie.
     *
     * @param forks liste des fourchettes souhaitees (attendu : 2 fourchettes)
     * @return vrai si toutes les fourchettes ont ete obtenues
     */
    @Override
    public boolean acquire(List<Integer> forks) {
        if (forks == null || forks.isEmpty()) {
            log.debug("{} : aucune fourchette demandee", properties.id());
            return true;
        }

        List<Integer> acquired = new ArrayList<>();

        // Phase 1 : acquisition sequentielle, fourchette par fourchette
        for (Integer forkId : forks) {
            ForkResponse response = acquireSingleFork(forkId);
            if (response == null || !response.granted()) {
                // Echec pour cette fourchette : on conserve celles deja acquises (faille §2)
                log.warn("{} : fourchette {} refusee, {} fourchette(s) conservee(s)",
                        properties.id(), forkId, acquired.size());
                return false;
            }
            acquired.add(forkId);
            log.debug("{} : fourchette {} acquise (total partiel : {})",
                    properties.id(), forkId, acquired.size());
        }

        log.info("{} : toutes les fourchettes acquises une par une : {}", properties.id(), acquired);
        return true;
    }

    /**
     * Libere les fourchettes une par une.
     *
     * @param forks fourchettes a liberer
     */
    @Override
    public void release(List<Integer> forks) {
        if (forks == null || forks.isEmpty()) {
            return;
        }

        for (Integer forkId : forks) {
            releaseSingleFork(forkId);
        }

        log.debug("{} : fourchettes liberees : {}", properties.id(), forks);
    }

    /**
     * Tente d'acquerir une seule fourchette via le superviseur.
     *
     * @param forkId identifiant de la fourchette
     * @return la reponse du superviseur, ou null en cas d'erreur reseau
     */
    private ForkResponse acquireSingleFork(Integer forkId) {
        try {
            ForkResponse response = restClient.post()
                    .uri(properties.supervisorUrl() + "/api/forks/acquire")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ForkRequest(properties.id(), List.of(forkId)))
                    .retrieve()
                    .body(ForkResponse.class);
            return response;
        } catch (RuntimeException e) {
            log.warn("Superviseur indisponible pour {} (fourchette {}) : {}",
                    properties.id(), forkId, e.getMessage());
            return null;
        }
    }

    /**
     * Libere une seule fourchette via le superviseur.
     *
     * @param forkId identifiant de la fourchette
     */
    private void releaseSingleFork(Integer forkId) {
        try {
            restClient.post()
                    .uri(properties.supervisorUrl() + "/api/forks/release")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ForkRequest(properties.id(), List.of(forkId)))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Liberation impossible aupres du superviseur pour {} (fourchette {}) : {}",
                    properties.id(), forkId, e.getMessage());
        }
    }
}
