package com.ing2.dining.graph.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.PartitionAssignment;

class WorkerServiceTest {

    private WorkerFaultInjector faults;
    private WorkerService worker;

    @BeforeEach
    void setUp() {
        faults = new WorkerFaultInjector();
        worker = new WorkerService("worker-1", new WorkerState(), faults);
        worker.acceptPartition(new PartitionAssignment("worker-1", 0, Map.of(
                "n0", List.of("n1", "n2", "n5"),
                "n1", List.of("n2"))));
    }

    @Test
    @DisplayName("le Worker calcule le degre sortant des noeuds de sa partition")
    void computesDegrees() {
        DegreeResult result = worker.computeDegree(new DegreeTask("t1", 0, Map.of(
                "n0", List.of("n1", "n2", "n5"),
                "n1", List.of("n2"))));

        assertThat(result.workerId()).isEqualTo("worker-1");
        assertThat(result.degrees()).containsEntry("n0", 3).containsEntry("n1", 1);
    }

    @Test
    @DisplayName("une tache rejouee renvoie le resultat memorise (idempotence)")
    void cachesTaskResults() {
        DegreeTask task = new DegreeTask("t1", 0, Map.of("n0", List.of("n1")));

        DegreeResult first = worker.computeDegree(task);
        DegreeResult second = worker.computeDegree(task);

        assertThat(second).isSameAs(first);
        assertThat(worker.status().completedTasks()).isEqualTo(1);
    }

    @Test
    @DisplayName("l'expansion ne renvoie que les noeuds possedes par le Worker")
    void expandsOwnedNodesOnly() {
        ExpansionResult result = worker.expand(new ExpansionRequest("e1",
                List.of("n0", "n1", "inconnu")));

        assertThat(result.handled()).containsExactly("n0", "n1");
        assertThat(result.successors()).containsEntry("n0", List.of("n1", "n2", "n5"));
        assertThat(result.discovered()).containsExactlyInAnyOrder("n1", "n2", "n5");
    }

    @Test
    @DisplayName("une panne ERROR fait echouer toutes les operations")
    void errorFaultFailsAllOperations() {
        faults.configure(WorkerFaultInjector.Mode.ERROR, 0, 0);

        assertThatThrownBy(() -> worker.expand(new ExpansionRequest("e1", List.of("n0"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("panne");
    }

    @Test
    @DisplayName("une panne FLAKY echoue N fois puis le Worker redevient disponible")
    void flakyFaultRecovers() {
        faults.configure(WorkerFaultInjector.Mode.FLAKY, 0, 2);

        assertThatThrownBy(() -> worker.expand(new ExpansionRequest("e1", List.of("n0"))))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> worker.expand(new ExpansionRequest("e2", List.of("n0"))))
                .isInstanceOf(IllegalStateException.class);

        ExpansionResult recovered = worker.expand(new ExpansionRequest("e3", List.of("n0")));
        assertThat(recovered.handled()).containsExactly("n0");
    }

    @Test
    @DisplayName("une panne SLOW retarde la reponse")
    void slowFaultDelaysResponse() {
        faults.configure(WorkerFaultInjector.Mode.SLOW, 80, 0);

        long start = System.nanoTime();
        worker.expand(new ExpansionRequest("e1", List.of("n0")));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isGreaterThanOrEqualTo(60);
    }

    @Test
    @DisplayName("le statut expose les partitions et l'etat des pannes")
    void exposesStatus() {
        assertThat(worker.status().partitions()).isEqualTo(1);
        assertThat(worker.status().ownedNodes()).isEqualTo(2);
        assertThat(worker.status().faults().mode()).isEqualTo("NONE");

        faults.configure(WorkerFaultInjector.Mode.FLAKY, 0, 3);
        assertThat(worker.status().faults().remainingFailures()).isEqualTo(3);
    }

    @Test
    @DisplayName("reset efface partitions, cache et pannes")
    void resetClearsEverything() {
        worker.computeDegree(new DegreeTask("t1", 0, Map.of("n0", List.of())));
        faults.configure(WorkerFaultInjector.Mode.ERROR, 0, 0);

        worker.reset();

        assertThat(worker.status().partitions()).isZero();
        assertThat(worker.status().completedTasks()).isZero();
        assertThat(worker.status().faults().mode()).isEqualTo("NONE");
    }
}
