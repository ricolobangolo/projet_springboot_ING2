package com.ing2.dining.graph.master;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.PartitionAssignment;
import com.ing2.dining.graph.config.GraphProperties;
import com.ing2.dining.graph.config.WorkerEndpoint;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;

/**
 * Transport HTTP du Master vers les Workers.
 *
 * <p>Chaque appel est protege par :
 * <ul>
 *   <li>un <b>timeout</b> (le Master ne bloque pas indefiniment) ;</li>
 *   <li>un <b>Retry</b> Resilience4j (tentatives configurables, avec backoff) ;</li>
 *   <li>un <b>CircuitBreaker</b> Resilience4j par Worker (echec rapide quand un
 *       Worker est durablement indisponible).</li>
 * </ul>
 *
 * <p>Les pannes sont signalees par {@link WorkerUnavailableException} ; le Master
 * peut alors redistribuer la tache a un autre Worker.
 */
@Component
@ConditionalOnProperty(name = "app.graph.transport", havingValue = "http", matchIfMissing = true)
public class HttpWorkerTransport implements WorkerTransport {

    private static final Logger log = LoggerFactory.getLogger(HttpWorkerTransport.class);

    private final RestClient client;
    private final GraphProperties properties;
    private final Map<String, Retry> retries = new ConcurrentHashMap<>();
    private final Map<String, CircuitBreaker> circuitBreakers = new ConcurrentHashMap<>();
    private final ExecutorService ioExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public HttpWorkerTransport(RestClient.Builder builder, GraphProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.workerTimeoutMs()))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(properties.workerTimeoutMs()));
        this.client = builder.requestFactory(requestFactory).build();
        this.properties = properties;
    }

    @Override
    public void assign(WorkerEndpoint worker, PartitionAssignment assignment) {
        post(worker, "/api/worker/partitions", assignment);
    }

    @Override
    public DegreeResult degree(WorkerEndpoint worker, DegreeTask task) {
        return post(worker, "/api/worker/degree", task, DegreeResult.class);
    }

    @Override
    public ExpansionResult expand(WorkerEndpoint worker, ExpansionRequest request) {
        return post(worker, "/api/worker/expand", request, ExpansionResult.class);
    }

    @Override
    public boolean ping(WorkerEndpoint worker) {
        try {
            client.get().uri(worker.url() + "/api/worker/info")
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.debug("Worker {} injoignable : {}", worker.id(), e.getMessage());
            return false;
        }
    }

    private void post(WorkerEndpoint worker, String path, Object body) {
        post(worker, path, body, Map.class);
    }

    private <T> T post(WorkerEndpoint worker, String path, Object body, Class<T> type) {
        Retry retry = retries.computeIfAbsent(worker.id(), this::newRetry);
        CircuitBreaker circuitBreaker = circuitBreakers.computeIfAbsent(worker.id(), this::newCircuitBreaker);

        Supplier<T> call = () -> {
            try {
                T response = client.post()
                        .uri(worker.url() + path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(type);
                if (response == null) {
                    throw new WorkerUnavailableException(worker.id(), "reponse vide");
                }
                return response;
            } catch (RestClientException e) {
                throw new WorkerUnavailableException(worker.id(), e.getMessage(), e);
            }
        };

        Supplier<T> decorated = Retry.decorateSupplier(retry,
                CircuitBreaker.decorateSupplier(circuitBreaker, call));

        Future<T> future = ioExecutor.submit(decorated::get);
        try {
            return future.get(properties.workerTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new WorkerUnavailableException(worker.id(), "timeout apres "
                    + properties.workerTimeoutMs() + " ms");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WorkerUnavailableException(worker.id(), "appel interrompu", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof WorkerUnavailableException unavailable) {
                throw unavailable;
            }
            throw new WorkerUnavailableException(worker.id(), cause);
        }
    }

    private Retry newRetry(String workerId) {
        return Retry.of("retry-" + workerId, RetryConfig.custom()
                .maxAttempts(properties.maxAttempts())
                .waitDuration(Duration.ofMillis(properties.retryBackoffMs()))
                .retryExceptions(WorkerUnavailableException.class)
                .build());
    }

    private CircuitBreaker newCircuitBreaker(String workerId) {
        return CircuitBreaker.of("worker-" + workerId, CircuitBreakerConfig.custom()
                .failureRateThreshold(properties.circuitBreakerFailureRate())
                .slidingWindowSize(properties.circuitBreakerSlidingWindow())
                .minimumNumberOfCalls(Math.min(3, properties.circuitBreakerSlidingWindow()))
                .waitDurationInOpenState(Duration.ofMillis(properties.circuitBreakerOpenMs()))
                .build());
    }

    /** Vue de diagnostic des disjoncteurs, exposee au Master. */
    public Map<String, String> circuitStates() {
        Map<String, String> states = new java.util.TreeMap<>();
        circuitBreakers.forEach((worker, breaker) -> states.put(worker, breaker.getState().name()));
        return states;
    }
}
