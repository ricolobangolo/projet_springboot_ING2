package com.ing2.dining.monitor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.ing2.dining.monitor.config.MonitorProperties;

/**
 * Moniteur du diner des philosophes (section 2 du sujet).
 *
 * <p>Il recoit les evenements HUNGRY, EATING et DONE emis par les philosophes, chacun
 * portant l'horloge logique locale de son emetteur. Il reconstruit l'historique, verifie
 * en continu l'invariant "une fourchette n'est detenue que par un philosophe a la fois"
 * et expose un tableau de bord temps reel (SSE) sur {@code /}.
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(MonitorProperties.class)
public class MonitorServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MonitorServiceApplication.class, args);
    }
}
