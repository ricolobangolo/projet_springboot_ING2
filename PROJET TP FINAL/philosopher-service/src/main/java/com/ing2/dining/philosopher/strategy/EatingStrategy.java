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

    /**
     * Verifie que les ressources restent detenues pendant l'utilisation.
     * Les strategies sans bail n'ont pas besoin de renouvellement.
     */
    default boolean maintainsOwnership(List<Integer> forks) {
        return true;
    }

    /**
     * Libere les ressources detenues, y compris une acquisition partielle apres une
     * interruption. Les strategies pedagogiques peuvent deliberement conserver une
     * acquisition partielle apres un refus ; l'appelant choisit alors entre la retenter
     * et la liberer. L'operation doit etre sure si aucune ressource n'a ete acquise.
     */
    void release(List<Integer> forks);
}
