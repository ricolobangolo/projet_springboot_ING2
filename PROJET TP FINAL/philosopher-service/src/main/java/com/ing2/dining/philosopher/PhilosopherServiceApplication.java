package com.ing2.dining.philosopher;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.ing2.dining.philosopher.config.PhilosopherProperties;

/**
 * Microservice philosophe.
 *
 * <p>Une instance = un philosophe (identifie par {@code app.philosopher.id}). Le mode
 * de repas est choisi par configuration :
 * <ul>
 *   <li>{@code NAIVE} : aucune ressource partagee (section 2) ;</li>
 *   <li>{@code SUPERVISED_NAIVE} : acquisition une par une (section 2, interblocage possible) ;</li>
 *   <li>{@code SUPERVISED} : acquisition atomique via le superviseur (sections 3.1 et 3.2) ;</li>
 *   <li>{@code TOKEN} : protocole distribue a jetons (section 3.3) ;</li>
 *   <li>{@code ZOOKEEPER} : verrou distribue (section 3.4).</li>
 * </ul>
 */
@SpringBootApplication
@EnableConfigurationProperties(PhilosopherProperties.class)
public class PhilosopherServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PhilosopherServiceApplication.class, args);
    }
}
