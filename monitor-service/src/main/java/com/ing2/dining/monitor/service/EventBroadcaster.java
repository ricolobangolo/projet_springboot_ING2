package com.ing2.dining.monitor.service;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.ing2.dining.common.domain.PhilosopherEvent;

import jakarta.annotation.PreDestroy;

/**
 * Diffusion des evenements vers les clients du tableau de bord.
 *
 * <p>Le transport retenu est SSE (Server-Sent Events) : le moniteur pousse chaque
 * evenement des son arrivee, sans interrogation periodique cote navigateur. Un
 * battement de coeur periodique maintient les connexions ouvertes au travers des
 * proxys et permet de detecter les clients disparus.
 */
@Component
public class EventBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(EventBroadcaster.class);

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    /** Abonne un client et retourne l'emetteur SSE correspondant. */
    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(throwable -> emitters.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("connected").data("monitor-service"));
        } catch (IOException e) {
            emitters.remove(emitter);
        }
        return emitter;
    }

    /** Diffuse un evenement a tous les clients abonnes. */
    public void publish(PhilosopherEvent event) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("event").data(event));
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
                log.debug("Client SSE retire : {}", e.getMessage());
            }
        }
    }

    public int subscribers() {
        return emitters.size();
    }

    /** Battement de coeur : maintient la connexion et elimine les clients morts. */
    @Scheduled(fixedDelayString = "${app.monitor.heartbeat-ms:15000}")
    public void heartbeat() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("heartbeat"));
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
            }
        }
    }

    /**
     * Ferme les connexions SSE a l'arret du contexte.
     *
     * <p>Sans cette fermeture, les requetes asynchrones restent ouvertes et empechent
     * l'application de s'arreter proprement (notamment dans les tests d'integration).
     */
    @PreDestroy
    public void close() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.complete();
            } catch (IllegalStateException e) {
                log.debug("Connexion SSE deja terminee : {}", e.getMessage());
            }
        }
        emitters.clear();
    }
}
