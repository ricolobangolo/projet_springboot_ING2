package com.ing2.dining.philosopher.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration d'un philosophe.
 *
 * <p>Un philosophe est identifie par {@code id} (par exemple {@code P3}) et possede la
 * fourchette portant le meme numero (convention du sujet : Pi gere Fi). Les fourchettes
 * souhaitees sont, par defaut, Fi et F(i+1), mais peuvent etre imposees par
 * {@code app.philosopher.forks} pour le protocole a jetons ("deux fourchettes
 * quelconques").
 *
 * @param id               identifiant du philosophe (P1, P2, ...)
 * @param mode             mode de repas
 * @param forkCount        nombre total de fourchettes / philosophes
 * @param forks            fourchettes souhaitees, vide = Fi et F(i+1)
 * @param monitorUrl       URL du moniteur
 * @param supervisorUrl    URL du superviseur (mode SUPERVISED)
 * @param coordinationUrl  URL du service de coordination (mode ZOOKEEPER)
 * @param peers            autres philosophes : identifiant -> URL de base (mode TOKEN)
 * @param thinkMinMs       duree minimale de reflexion
 * @param thinkMaxMs       duree maximale de reflexion
 * @param eatMinMs         duree minimale du repas
 * @param eatMaxMs         duree maximale du repas
 * @param retryDelayMs     pause apres un refus de fourchettes
 * @param tokenTimeoutMs   delai maximal d'attente des jetons avant retransmission
 * @param tokenMaxAttempts nombre maximal de tentatives du protocole a jetons
 * @param loopDelayMs      pause entre deux cycles
 * @param httpConnectTimeoutMs timeout de connexion des appels HTTP
 * @param httpReadTimeoutMs    timeout de lecture des appels HTTP
 * @param autoStart        demarre automatiquement la boucle au lancement
 * @param kafkaEnabled     publie aussi les evenements sur Kafka
 */
@ConfigurationProperties(prefix = "app.philosopher")
public record PhilosopherProperties(
        String id,
        EatingMode mode,
        int forkCount,
        List<Integer> forks,
        String monitorUrl,
        String supervisorUrl,
        String coordinationUrl,
        Map<String, String> peers,
        long thinkMinMs,
        long thinkMaxMs,
        long eatMinMs,
        long eatMaxMs,
        long retryDelayMs,
        long tokenTimeoutMs,
        int tokenMaxAttempts,
        long loopDelayMs,
        long httpConnectTimeoutMs,
        long httpReadTimeoutMs,
        boolean autoStart,
        boolean kafkaEnabled) {

    public PhilosopherProperties {
        id = (id == null || id.isBlank()) ? "P1" : id.trim();
        mode = mode == null ? EatingMode.NAIVE : mode;
        forkCount = forkCount <= 0 ? 5 : forkCount;
        forks = forks == null ? List.of() : List.copyOf(forks);
        monitorUrl = monitorUrl == null ? "http://localhost:8081" : monitorUrl;
        supervisorUrl = supervisorUrl == null ? "http://localhost:8082" : supervisorUrl;
        coordinationUrl = coordinationUrl == null ? "http://localhost:8083" : coordinationUrl;
        peers = peers == null ? Map.of() : Map.copyOf(peers);
        thinkMinMs = Math.max(1, thinkMinMs);
        thinkMaxMs = Math.max(thinkMinMs, thinkMaxMs);
        eatMinMs = Math.max(1, eatMinMs);
        eatMaxMs = Math.max(eatMinMs, eatMaxMs);
        retryDelayMs = Math.max(0, retryDelayMs);
        tokenTimeoutMs = Math.max(100, tokenTimeoutMs);
        tokenMaxAttempts = Math.max(1, tokenMaxAttempts);
        loopDelayMs = Math.max(0, loopDelayMs);
        httpConnectTimeoutMs = Math.max(100, httpConnectTimeoutMs);
        httpReadTimeoutMs = Math.max(100, httpReadTimeoutMs);
    }

    /**
     * Fourchettes souhaitees : la valeur explicite si elle existe, sinon Fi et F(i+1)
     * (dans l'ordre circulaire).
     */
    public List<Integer> wantedForks() {
        if (!forks.isEmpty()) {
            return forks;
        }
        int index = philosopherNumber();
        int first = ((index - 1) % forkCount) + 1;
        int second = (first % forkCount) + 1;
        return List.of(first, second);
    }

    /** Numero extrait de l'identifiant (P3 -> 3), 1 par defaut. */
    public int philosopherNumber() {
        String digits = id.replaceAll("\\D+", "");
        if (digits.isEmpty()) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(digits));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** Proprietaire conventionnel d'une fourchette : Fi appartient a Pi. */
    public static String ownerOf(int forkId) {
        return "P" + forkId;
    }

    /** Fourchette possedee par ce philosophe : Fi pour Pi (dans l'ordre circulaire). */
    public int ownedForkId() {
        return ((philosopherNumber() - 1) % forkCount) + 1;
    }
}
