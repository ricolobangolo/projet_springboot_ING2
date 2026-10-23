package com.ing2.dining.common.util;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fabrique d'identifiants courts et uniques pour les evenements, demandes et taches.
 */
public final class Ids {

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private Ids() {
    }

    public static String newId(String prefix) {
        return prefix + "-" + Long.toString(System.currentTimeMillis(), 36)
                + "-" + Long.toString(SEQUENCE.incrementAndGet(), 36);
    }

    public static String uuid() {
        return UUID.randomUUID().toString();
    }
}
