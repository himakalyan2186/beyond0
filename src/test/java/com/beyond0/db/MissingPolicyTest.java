package com.beyond0.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MissingPolicyTest {
    private static final long THRESHOLD = 15_000;

    private Bag bag(BagStatus status, Long lastSeen) {
        return new Bag("TAG1", 1L, "12A", status, false, lastSeen, 0L);
    }

    @Test
    void recentlySeenBagIsNotAbsent() {
        assertFalse(MissingPolicy.shouldEmitAbsent(bag(BagStatus.ACTIVE, 95_000L), 100_000L, THRESHOLD, false));
    }

    @Test
    void staleActiveBagIsAbsent() {
        assertTrue(MissingPolicy.shouldEmitAbsent(bag(BagStatus.ACTIVE, 50_000L), 100_000L, THRESHOLD, false));
    }

    @Test
    void reloadModeSuppressesAlertsForActiveBags() {
        assertFalse(MissingPolicy.shouldEmitAbsent(bag(BagStatus.ACTIVE, 50_000L), 100_000L, THRESHOLD, true));
    }

    @Test
    void approvedBagLeavingIsStillRecordedDuringReload() {
        assertTrue(MissingPolicy.shouldEmitAbsent(bag(BagStatus.CHECKOUT_APPROVED, 50_000L), 100_000L, THRESHOLD, true));
    }

    @Test
    void alreadyAlertedOrCheckedOutBagsAreNotReEmitted() {
        assertFalse(MissingPolicy.shouldEmitAbsent(bag(BagStatus.MISSING_ALERT, 50_000L), 100_000L, THRESHOLD, false));
        assertFalse(MissingPolicy.shouldEmitAbsent(bag(BagStatus.CHECKED_OUT, 50_000L), 100_000L, THRESHOLD, false));
        assertFalse(MissingPolicy.shouldEmitAbsent(bag(BagStatus.TAMPERED, 50_000L), 100_000L, THRESHOLD, false));
    }
}