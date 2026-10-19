package com.ing2.dining.common.domain;

import java.util.List;

/**
 * Vue de l'etat des fourchettes exposee par le superviseur.
 *
 * @param forkId   identifiant de la fourchette
 * @param holderId identifiant du detenteur courant, {@code null} si libre
 * @param available vrai si la fourchette est libre
 * @param version  compteur de version, incremente a chaque changement d'etat
 */
public record ForkState(int forkId, String holderId, boolean available, long version) {
}
