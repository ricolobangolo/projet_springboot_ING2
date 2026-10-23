package com.example.commande;

import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;

@RestController
@RequestMapping("/commandes")
public class CommandeController {

    private static final Logger log = LoggerFactory.getLogger(CommandeController.class);

    private final RestTemplate restTemplate;
    private final String clientServiceUrl;

    public CommandeController(RestTemplate restTemplate,
                              @Value("${client.service.url:http://localhost:8081}") String clientServiceUrl) {
        this.restTemplate = restTemplate;
        this.clientServiceUrl = clientServiceUrl;
    }

    /**
     * Le TP appelle volontairement /clients/1 (le numero de commande ne sert qu'au message).
     * Le retour CompletableFuture est requis par @TimeLimiter.
     */
    @Retry(name = "clientService")
    @CircuitBreaker(name = "clientService", fallbackMethod = "clientFallback")
    @TimeLimiter(name = "clientService", fallbackMethod = "clientFallback")
    @GetMapping("/{id}")
    public CompletableFuture<String> getCommande(@PathVariable Long id) {
        return CompletableFuture.supplyAsync(() -> {
            Client client = restTemplate.getForObject(
                    clientServiceUrl + "/clients/1",
                    Client.class);

            return "Commande " + id + " pour le client " + client.nom();
        });
    }

    public CompletableFuture<String> clientFallback(Long id, Throwable exception) {
        log.warn("Fallback declenche pour la commande {} : {}", id, exception.toString());
        return CompletableFuture.completedFuture(
                "Service Client indisponible. Commande " + id + " traitee en mode degrade.");
    }
}
