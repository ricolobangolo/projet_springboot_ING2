package com.ing2.dining.common.graph;

/**
 * Strategies de partitionnement du graphe proposees au Master (section 5, point 2).
 */
public enum PartitioningStrategy {

    /** Decoupage en intervalles contigus sur l'ordre des noeuds (simple, previsible). */
    RANGE,

    /** Hachage du nom de noeud : repartition plus uniforme pour des degres heterogenes. */
    HASH,

    /**
     * Distribution en tourniquet (round-robin) : garantit un ecart d'au plus 1 noeud
     * entre partitions, utile pour l'equilibrage de charge.
     */
    ROUND_ROBIN
}
