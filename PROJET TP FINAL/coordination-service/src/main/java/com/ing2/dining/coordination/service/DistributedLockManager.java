package com.ing2.dining.coordination.service;

import java.util.List;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.common.lock.LockState;

/**
 * Abstraction du gestionnaire de verrous distribues.
 *
 * <p>Deux implementations coexistent : memoire locale (tests, demonstration) et
 * ZooKeeper/Apache Curator (deploiement). Les deux exposent des baux : un verrou
 * expire si son detenteur ne le libere pas.
 */
public interface DistributedLockManager {

    LockResponse acquire(String lockName, LockRequest request);

    boolean release(String lockName, LockReleaseRequest request);

    boolean renew(String lockName, LockRenewalRequest request);

    List<LockState> locks();

    void reset();

    String backend();
}
