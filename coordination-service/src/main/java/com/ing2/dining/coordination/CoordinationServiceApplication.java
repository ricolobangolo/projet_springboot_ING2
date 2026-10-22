package com.ing2.dining.coordination;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.ing2.dining.coordination.config.CoordinationProperties;

/**
 * Service de coordination distribuee (section 3.4).
 *
 * <p>Deux backends interchangeables :
 * <ul>
 *   <li>{@code zookeeper} : verrous distribues Apache Curator/ZooKeeper ;</li>
 *   <li>{@code local} (par defaut) : verrous en memoire, pour les tests et les
 *       demonstrations sans infrastructure.</li>
 * </ul>
 *
 * <p>L'API expose des baux (leases) : un verrou non libere expire automatiquement,
 * ce qui evite qu'un philosophe defaillant bloque une fourchette indefiniment.
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(CoordinationProperties.class)
public class CoordinationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CoordinationServiceApplication.class, args);
    }
}
