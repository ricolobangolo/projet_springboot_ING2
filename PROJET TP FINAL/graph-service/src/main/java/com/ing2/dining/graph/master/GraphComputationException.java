package com.ing2.dining.graph.master;

/**
 * Le calcul distribue n'a pas pu produire un resultat complet (Worker indisponible,
 * graphe invalide, resultats manquants).
 */
public class GraphComputationException extends RuntimeException {

    public GraphComputationException(String message) {
        super(message);
    }

    public GraphComputationException(String message, Throwable cause) {
        super(message, cause);
    }
}
