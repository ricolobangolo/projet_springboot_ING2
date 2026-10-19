package com.ing2.dining.common.domain;

/**
 * Etats possibles d'un philosophe. Le cycle nominal est
 * THINKING -> HUNGRY -> EATING -> THINKING (cf. section 1 du sujet).
 */
public enum PhilosopherState {

    THINKING("Pense"),
    HUNGRY("A faim"),
    EATING("Mange");

    private final String label;

    PhilosopherState(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
