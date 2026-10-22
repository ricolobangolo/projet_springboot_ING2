package com.ing2.dining.graph;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.ing2.dining.graph.config.GraphProperties;

/**
 * Service de calcul distribue sur un graphe (section 5 du sujet).
 *
 * <p>Le meme artefact peut jouer les roles de Master, de Worker ou les deux :
 * <ul>
 *   <li><b>Master</b> : partitionne le graphe, distribue les taches, collecte et
 *       consolide les resultats, gere les pannes des Workers ;</li>
 *   <li><b>Worker</b> : calcule le degre des noeuds de sa partition et repond aux
 *       expansions de frontiere pour le BFS distribue.</li>
 * </ul>
 *
 * <p>Les communications Master - Worker passent par HTTP (transport nominal) ou par
 * un reseau en processus pour les tests et les benchmarks sans infrastructure.
 */
@SpringBootApplication
@EnableConfigurationProperties(GraphProperties.class)
public class GraphServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GraphServiceApplication.class, args);
    }
}
