package com.ing2.dining.graph.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.ing2.dining.graph.master.GraphComputationException;

/**
 * Reponses d'erreur uniformes (RFC 9457) du service de graphe.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail onBadRequest(IllegalArgumentException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
        problem.setTitle("Requete invalide");
        return problem;
    }

    @ExceptionHandler(GraphComputationException.class)
    public ProblemDetail onUnavailable(GraphComputationException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
        problem.setTitle("Calcul distribue incomplet");
        return problem;
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail onWorkerFailure(IllegalStateException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage());
        problem.setTitle("Panne du Worker");
        return problem;
    }
}
