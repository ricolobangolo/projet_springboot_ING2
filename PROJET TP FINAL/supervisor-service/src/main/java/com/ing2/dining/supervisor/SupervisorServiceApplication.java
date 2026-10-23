package com.ing2.dining.supervisor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.ing2.dining.supervisor.config.SupervisorProperties;

/**
 * Superviseur de fourchettes (sections 3, 3.1 et 3.2 du sujet).
 *
 * <p>Le superviseur ne realise aucun controle global de coherence : il attribue une
 * fourchette lorsqu'elle est libre et accepte sa liberation. Deux implementations
 * sont disponibles :
 * <ul>
 *   <li>{@code unsafe} : sequence lecture / verification / ecriture sans verrou ;</li>
 *   <li>{@code locked} : meme sequence protegee par un verrou, section critique atomique.</li>
 * </ul>
 */
@SpringBootApplication
@EnableConfigurationProperties(SupervisorProperties.class)
public class SupervisorServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(SupervisorServiceApplication.class, args);
    }
}
