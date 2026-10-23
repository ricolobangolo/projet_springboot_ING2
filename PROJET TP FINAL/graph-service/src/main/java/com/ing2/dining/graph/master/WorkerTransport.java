package com.ing2.dining.graph.master;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.PartitionAssignment;
import com.ing2.dining.graph.config.WorkerEndpoint;

/**
 * Transport Master -> Worker.
 *
 * <p>Deux implementations :
 * <ul>
 *   <li>{@link HttpWorkerTransport} : appels REST entre microservices (deploiement) ;</li>
 *   <li>{@link InProcessWorkerTransport} : appels directs dans la meme JVM (tests,
 *       benchmarks, demonstration sans infrastructure).</li>
 * </ul>
 */
public interface WorkerTransport {

    void assign(WorkerEndpoint worker, PartitionAssignment assignment);

    DegreeResult degree(WorkerEndpoint worker, DegreeTask task);

    ExpansionResult expand(WorkerEndpoint worker, ExpansionRequest request);

    boolean ping(WorkerEndpoint worker);
}
