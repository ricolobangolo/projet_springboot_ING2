package com.ing2.dining.philosopher.config;

/**
 * Modes de repas d'un philosophe, correspondant aux sections du sujet.
 */
public enum EatingMode {

    /** Section 2 : aucune ressource partagee, les philosophes mangent quand ils veulent. */
    NAIVE,

    /**
     * Section 2 (superviseur naive) : acquisition fourchette par fourchette, sans controle global.
     * Le philosophe demande une premiere fourchette, puis la seconde. Si la seconde est refusee,
     * il conserve la premiere (risque d'interblocage). Ce mode reproduit la faille decrite dans
     * l'enonce avant les corrections des sections 3.1 et 3.2.
     */
    SUPERVISED_NAIVE,

    /**
     * Section 3 : attribution des fourchettes par le supervisor-service.
     * Les deux fourchettes sont demandees en une seule requete atomique.
     */
    SUPERVISED,

    /** Section 3.3 : protocole distribue par jetons, sans superviseur central. */
    TOKEN,

    /** Section 3.4 : verrou distribue (ZooKeeper via coordination-service). */
    ZOOKEEPER
}
