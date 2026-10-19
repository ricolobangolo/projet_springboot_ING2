package com.ing2.dining.monitor.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.common.util.Topics;
import com.ing2.dining.monitor.service.DashboardService;
import com.ing2.dining.monitor.service.EventBroadcaster;
import com.ing2.dining.monitor.service.EventStore;

import tools.jackson.databind.ObjectMapper;

/**
 * Consommation asynchrone des evenements via Kafka (section 6 : communication
 * asynchrone entre microservices).
 *
 * <p>Active uniquement lorsque {@code app.monitor.kafka-enabled=true}, afin que le
 * moniteur reste utilisable en HTTP seul (mode par defaut, sans infrastructure Kafka).
 * Le meme evenement peut arriver par HTTP et par Kafka : l'idempotence du
 * {@link EventStore} garantit qu'il n'est comptabilise qu'une fois.
 */
@Component
@EnableKafka
@ConditionalOnProperty(name = "app.monitor.kafka-enabled", havingValue = "true")
public class KafkaEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventConsumer.class);

    private final ObjectMapper objectMapper;
    private final EventStore store;
    private final EventBroadcaster broadcaster;
    private final DashboardService dashboardService;

    public KafkaEventConsumer(ObjectMapper objectMapper, EventStore store,
                              EventBroadcaster broadcaster, DashboardService dashboardService) {
        this.objectMapper = objectMapper;
        this.store = store;
        this.broadcaster = broadcaster;
        this.dashboardService = dashboardService;
    }

    @KafkaListener(topics = Topics.DINING_EVENTS, groupId = "${spring.kafka.consumer.group-id:monitor-service}")
    public void onEvent(String payload) {
        try {
            PhilosopherEvent event = objectMapper.readValue(payload, PhilosopherEvent.class);
            if (store.record(event)) {
                broadcaster.publish(event);
                dashboardService.snapshot();
            }
        } catch (RuntimeException e) {
            log.warn("Evenement Kafka illisible, ignore : {}", e.getMessage());
        }
    }
}
