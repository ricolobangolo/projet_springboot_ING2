package com.ing2.dining.graph.master;

/**
 * Un Worker n'a pas pu traiter une requete apres les tentatives et le timeout du Master.
 */
public class WorkerUnavailableException extends RuntimeException {

    private final String workerId;

    public WorkerUnavailableException(String workerId, String message) {
        super(message);
        this.workerId = workerId;
    }

    public WorkerUnavailableException(String workerId, String message, Throwable cause) {
        super(message, cause);
        this.workerId = workerId;
    }

    public WorkerUnavailableException(String workerId, Throwable cause) {
        super(cause == null ? "Worker indisponible" : cause.getMessage(), cause);
        this.workerId = workerId;
    }

    public String workerId() {
        return workerId;
    }
}
