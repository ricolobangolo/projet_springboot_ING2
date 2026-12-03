package com.ing2.dining.supervisor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration du superviseur.
 *
 * @param forkCount        nombre de fourchettes gerees (N philosophes -> N fourchettes)
 * @param locked           vrai par defaut : la section critique est protegee par un verrou
 * @param unsafeDelayMicros delai artificiel insere entre la lecture et l'ecriture dans le
 *                           chemin non verrouille, afin de rendre la condition de course
 *                           observable de maniere reproductible (demonstration 3.1)
 */
@ConfigurationProperties(prefix = "app.supervisor")
public record SupervisorProperties(int forkCount, boolean locked, long unsafeDelayMicros) {

    public static final long MAX_UNSAFE_DELAY_MICROS = 5_000;

    public SupervisorProperties {
        forkCount = forkCount <= 0 ? 5 : forkCount;
        unsafeDelayMicros = Math.clamp(unsafeDelayMicros, 0, MAX_UNSAFE_DELAY_MICROS);
    }
}
