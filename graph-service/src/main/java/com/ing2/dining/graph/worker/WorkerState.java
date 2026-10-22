package com.ing2.dining.graph.worker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.ing2.dining.common.graph.DegreeResult;

/**
 * Etat local d'un Worker : partitions recues du Master, listes d'adjacence
 * correspondantes et cache des resultats de degre deja calcules.
 *
 * <p>Le cache garantit l'idempotence : si le Master renvoie une tache dont le
 * resultat a deja ete produit (reprise apres timeout, resultat tardif), le Worker
 * renvoie le meme resultat sans le recalculer.
 */
public final class WorkerState {

    private static final int MAX_REMEMBERED_TASKS = 2_048;

    private final Map<Integer, Map<String, List<String>>> partitions = new ConcurrentHashMap<>();
    private final Map<String, List<String>> ownedAdjacency = new ConcurrentHashMap<>();
    private final Map<String, DegreeResult> completedTasks = new ConcurrentHashMap<>();

    public void assign(int partition, Map<String, List<String>> adjacency) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        adjacency.forEach((node, successors) -> copy.put(node, List.copyOf(successors)));
        partitions.put(partition, copy);
        ownedAdjacency.putAll(copy);
    }

    public List<String> adjacencyOf(String node) {
        return ownedAdjacency.get(node);
    }

    public DegreeResult completed(String taskId) {
        return completedTasks.get(taskId);
    }

    public void remember(DegreeResult result) {
        if (completedTasks.size() >= MAX_REMEMBERED_TASKS) {
            completedTasks.clear();
        }
        completedTasks.put(result.taskId(), result);
    }

    public int partitionCount() {
        return partitions.size();
    }

    public int ownedNodeCount() {
        return ownedAdjacency.size();
    }

    public int completedTaskCount() {
        return completedTasks.size();
    }

    public List<Integer> partitionIndexes() {
        return new ArrayList<>(partitions.keySet());
    }

    public void clear() {
        partitions.clear();
        ownedAdjacency.clear();
        completedTasks.clear();
    }
}
