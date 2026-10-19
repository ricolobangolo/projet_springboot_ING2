package com.ing2.dining.supervisor.domain;

import java.time.Instant;

/**
 * Etat interne d'une fourchette cote superviseur.
 */
public final class Fork {

    private final int forkId;

    /*
     * holderId est volatile : le probleme de la section 3.1 est une condition de course
     * "verifier puis agir" (check-then-act), pas un probleme de visibilite memoire.
     * Rendre le champ volatile isole donc correctement la faille demontee.
     */
    private volatile String holderId;
    private volatile long version;
    private volatile Instant acquiredAt;

    public Fork(int forkId) {
        this.forkId = forkId;
    }

    public int forkId() {
        return forkId;
    }

    public String holderId() {
        return holderId;
    }

    public long version() {
        return version;
    }

    public Instant acquiredAt() {
        return acquiredAt;
    }

    public boolean isFree() {
        return holderId == null;
    }

    public void assignTo(String philosopherId) {
        this.holderId = philosopherId;
        this.version++;
        this.acquiredAt = Instant.now();
    }

    public void free() {
        this.holderId = null;
        this.version++;
        this.acquiredAt = null;
    }
}
