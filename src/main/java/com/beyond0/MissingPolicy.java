package com.beyond0.domain;

public final class MissingPolicy {
    private MissingPolicy() {}

    /** True if the reader hasn't seen this bag for longer than the threshold. */
    public static boolean isAbsent(Bag bag, long now, long thresholdMs) {
        if (bag.lastSeen() == null) return false;
        return now - bag.lastSeen() > thresholdMs;
    }

    /**
     * Should the monitor send TAG_ABSENT for this bag right now?
     * - approved checkout: always yes (the bag is legitimately leaving, even during reload)
     * - reload mode open: no alerts for active bags
     * - otherwise: yes for bags that are supposed to be inside
     */
    public static boolean shouldEmitAbsent(Bag bag, long now, long thresholdMs, boolean reloadActive) {
        if (!isAbsent(bag, now, thresholdMs)) return false;
        if (bag.status() == BagStatus.CHECKOUT_APPROVED) return true;
        if (reloadActive) return false;
        return bag.status() == BagStatus.ACTIVE
            || bag.status() == BagStatus.CHECKOUT_REQUESTED;
    }
}