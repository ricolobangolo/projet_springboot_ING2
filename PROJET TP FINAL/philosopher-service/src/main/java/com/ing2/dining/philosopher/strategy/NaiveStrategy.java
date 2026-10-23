package com.ing2.dining.philosopher.strategy;

import java.util.List;

import org.springframework.stereotype.Component;

import com.ing2.dining.philosopher.config.EatingMode;

/**
 * Philosophes gates (section 2) : aucune ressource n'est partagee, aucune fourchette
 * n'est demandee. Tous les philosophes peuvent manger simultanement.
 */
@Component
public class NaiveStrategy implements EatingStrategy {

    @Override
    public EatingMode mode() {
        return EatingMode.NAIVE;
    }

    @Override
    public boolean acquire(List<Integer> forks) {
        return true;
    }

    @Override
    public void release(List<Integer> forks) {
        // Aucune ressource a liberer.
    }
}
