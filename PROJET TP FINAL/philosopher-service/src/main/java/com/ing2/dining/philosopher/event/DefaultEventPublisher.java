package com.ing2.dining.philosopher.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.common.util.Topics;
import com.ing2.dining.philosopher.config.PhilosopherProperties;

import tools.jackson.databind.ObjectMapper;

/**
 * Publication des evenements vers le moniteur.
 *
 * <p>Le transport HTTP est le mode nominal : le moniteur peut etre absent sans arreter
 * le philosophe (l'echec est journalise, l'evenement est simplement perdu, ce qui est
 * acceptable pour de l'observation). Le transport Kafka est active par configuration
 * et utilise le meme evenement serialise en JSON.
 */
@Component
public class DefaultEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(DefaultEventPublisher.class);

    private final RestClient restClient;
    private final PhilosopherProperties properties;
    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public DefaultEventPublisher(RestClient philosopherRestClient,
                                 PhilosopherProperties properties,
                                 ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate,
                                 ObjectMapper objectMapper) {
        this.restClient = philosopherRestClient;
        this.properties = properties;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(PhilosopherEvent event) {
        sendHttp(event);
        if (properties.kafkaEnabled()) {
            sendKafka(event);
        }
    }

    private void sendHttp(PhilosopherEvent event) {
        try {
            restClient.post()
                    .uri(properties.monitorUrl() + "/api/events")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(event)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            log.debug("Moniteur indisponible, evenement {} non transmis : {}", event.eventId(), e.getMessage());
        }
    }

    private void sendKafka(PhilosopherEvent event) {
        KafkaTemplate<String, String> template = kafkaTemplate.getIfAvailable();
        if (template == null) {
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(event);
            template.send(Topics.DINING_EVENTS, event.philosopherId(), payload);
        } catch (RuntimeException e) {
            log.warn("Publication Kafka impossible pour {} : {}", event.eventId(), e.getMessage());
        }
    }
}
