package com.ing2.dining.graph.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.ing2.dining.graph.worker.WorkerFaultInjector;
import com.ing2.dining.graph.worker.WorkerService;
import com.ing2.dining.graph.worker.WorkerState;

/**
 * Instancie le Worker porte par ce processus (role WORKER ou BOTH).
 *
 * <p>Le transport en processus cree ses propres instances de {@link WorkerService}
 * pour simuler plusieurs Workers dans une seule JVM.
 */
@Configuration
public class WorkerConfig {

    @Bean
    public WorkerService workerService(GraphProperties properties) {
        return new WorkerService(properties.workerId(), new WorkerState(), new WorkerFaultInjector());
    }
}
