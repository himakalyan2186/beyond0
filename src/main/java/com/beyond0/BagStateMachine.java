package com.beyond0.domain;

import java.util.EnumMap;
import java.util.Map;

import static com.beyond0.domain.BagEvent.*;
import static com.beyond0.domain.BagStatus.*;

public final class BagStateMachine {
    private static final Map<BagStatus, Map<BagEvent, BagStatus>> TABLE = new EnumMap<>(BagStatus.class);

    static {
        for (BagStatus s : BagStatus.values()) {
            TABLE.put(s, new EnumMap<>(BagEvent.class));
        }

        // Checkout flow
        add(ACTIVE, CHECKOUT_REQUEST, CHECKOUT_REQUESTED);
        add(CHECKOUT_REQUESTED, CHECKOUT_APPROVE, CHECKOUT_APPROVED);
        add(CHECKOUT_REQUESTED, CHECKOUT_CANCEL, ACTIVE);
        add(CHECKOUT_APPROVED, CHECKOUT_CANCEL, ACTIVE);

        // Tag leaves the compartment
        add(CHECKOUT_APPROVED, TAG_ABSENT, CHECKED_OUT);
        add(ACTIVE, TAG_ABSENT, MISSING_ALERT);
        add(CHECKOUT_REQUESTED, TAG_ABSENT, MISSING_ALERT);

        // Tag comes back
        add(MISSING_ALERT, TAG_PRESENT, ACTIVE);

        // Tampering (not applied to CHECKOUT_APPROVED / CHECKED_OUT on purpose)
        add(ACTIVE, TAMPER_DETECTED, TAMPERED);
        add(CHECKOUT_REQUESTED, TAMPER_DETECTED, TAMPERED);
        add(MISSING_ALERT, TAMPER_DETECTED, TAMPERED);
        add(TAMPERED, TAMPER_RESET, ACTIVE);
    }

    private BagStateMachine() {}

    private static void add(BagStatus from, BagEvent event, BagStatus to) {
        TABLE.get(from).put(event, to);
    }

    /**
     * Decides what happens when an event hits a bag in the given status.
     * - legal transition: returns it
     * - sensor event that doesn't apply: returns a no-change transition
     * - command that doesn't apply: throws IllegalTransitionException
     */
    public static Transition decide(BagStatus from, BagEvent event) {
        BagStatus to = TABLE.get(from).get(event);
        if (to != null) return new Transition(from, to);
        if (event.isSensor()) return new Transition(from, from);
        throw new IllegalTransitionException(from, event);
    }
}