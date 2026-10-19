package com.ing2.dining.common.domain;

/**
 * Types d'evenements traces par le moniteur. Les evenements HUNGRY, EATING et DONE
 * sont ceux demandes par le sujet (section 2). Les autres enrichissent l'observation
 * des protocoles (superviseur, jetons, verrous distribues).
 */
public enum EventType {

    THINKING,
    HUNGRY,
    EATING,
    DONE,
    FORK_ACQUIRED,
    FORK_RELEASED,
    FORK_DENIED,
    TOKEN_SENT,
    TOKEN_RECEIVED,
    REQUEST_SENT,
    REQUEST_RECEIVED,
    LOCK_ACQUIRED,
    LOCK_RELEASED,
    LOCK_DENIED,
    ERROR
}
