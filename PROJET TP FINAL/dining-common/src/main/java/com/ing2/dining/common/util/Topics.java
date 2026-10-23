package com.ing2.dining.common.util;

/**
 * Constantes partagees entre microservices (topics Kafka, chemins d'API, en-tetes).
 */
public final class Topics {

    /** Topic des evenements des philosophes consommes par le moniteur. */
    public static final String DINING_EVENTS = "dining.events";

    /** Topic des demandes de fourchettes (protocole distribue). */
    public static final String TOKEN_REQUESTS = "dining.token-requests";

    /** Topic des transferts de jetons. */
    public static final String TOKEN_TRANSFERS = "dining.token-transfers";

    /** Topic des taches Master -> Worker. */
    public static final String GRAPH_TASKS = "graph.tasks";

    /** Topic des resultats Worker -> Master. */
    public static final String GRAPH_RESULTS = "graph.results";

    private Topics() {
    }
}
