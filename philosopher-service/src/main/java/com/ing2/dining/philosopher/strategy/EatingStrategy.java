package com.ing2.dining.philosopher.strategy;

import java.util.List;

import com.ing2.dining.philosopher.config.EatingMode;

/**
 * Strategie d'acces aux fourchettes.
 *
 * <p>La boucle de vie du philosophe est independante de la strategie : elle pense,
 * signale sa faim, demande les fourchettes, mange puis libere. Changer de mode revient
 * a changer l'implementation injectee.
 */
public interface EatingStrategy {

    EatingMode mode();

    /**
     * Tente d'obtenir les fourchettes.
     *
     * @return vrai si le repas peut commencer
     */
    boolean acquire(List<Integer> forks) throws InterruptedException;

    /** Libere les fourchettes apres le repas. */
    void release(List<Integer> forks);
}
