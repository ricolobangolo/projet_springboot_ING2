package com.ing2.dining.philosopher.config;

/**
 * Modes de repas d'un philosophe, correspondant aux sections du sujet.
 */
public enum EatingMode {

    /** Section 2 : aucune ressource partagee, les philosophes mangent quand ils veulent. */
    NAIVE,

    /** Section 3 : attribution des fourchettes par le supervisor-service. */
    SUPERVISED,

    /** Section 3.3 : protocole distribue par jetons, sans superviseur central. */
    TOKEN,

    /** Section 3.4 : verrou distribue (ZooKeeper via coordination-service). */
    ZOOKEEPER
}
