package com.ing2.dining.philosopher.support;

import java.util.function.BooleanSupplier;

/**
 * Petite attente active utilisee par les tests asynchrones (pas de dependance externe).
 */
public final class Await {

    private Await() {
    }

    public static void until(BooleanSupplier condition, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Attente interrompue", e);
            }
        }
        throw new AssertionError("Condition non satisfaite apres " + timeoutMs + " ms");
    }
}
