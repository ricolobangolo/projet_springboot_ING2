package com.ing2.dining.philosopher.event;

import com.ing2.dining.common.domain.PhilosopherEvent;

/**
 * Port de sortie des evenements d'un philosophe.
 *
 * <p>L'implementation par defaut envoie les evenements au moniteur par HTTP et,
 * si {@code app.philosopher.kafka-enabled=true}, les publie egalement sur Kafka.
 * L'interface permet de tester la boucle de vie avec un collecteur en memoire.
 */
public interface EventPublisher {

    void publish(PhilosopherEvent event);
}
