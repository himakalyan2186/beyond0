package com.beyond0.domain;

import org.junit.jupiter.api.Test;

import static com.beyond0.domain.BagEvent.*;
import static com.beyond0.domain.BagStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class BagStateMachineTest {

    private BagStatus run(BagStatus start, BagEvent... events) {
        BagStatus s = start;
        for (BagEvent e : events) s = BagStateMachine.decide(s, e).to();
        return s;
    }

    @Test
    void normalCheckoutFlow() {
        assertEquals(CHECKED_OUT,
                run(ACTIVE, CHECKOUT_REQUEST, CHECKOUT_APPROVE, TAG_ABSENT));
    }

    @Test
    void cannotApproveWithoutRequest() {
        assertThrows(IllegalTransitionException.class,
                () -> BagStateMachine.decide(ACTIVE, CHECKOUT_APPROVE));
    }

    @Test
    void cancelReturnsToActive() {
        assertEquals(ACTIVE, run(ACTIVE, CHECKOUT_REQUEST, CHECKOUT_CANCEL));
        assertEquals(ACTIVE, run(ACTIVE, CHECKOUT_REQUEST, CHECKOUT_APPROVE, CHECKOUT_CANCEL));
    }

    @Test
    void absentActiveBagRaisesMissingAndRecovers() {
        assertEquals(MISSING_ALERT, run(ACTIVE, TAG_ABSENT));
        assertEquals(ACTIVE, run(ACTIVE, TAG_ABSENT, TAG_PRESENT));
    }

    @Test
    void unapprovedCheckoutRequestStillAlertsIfBagLeaves() {
        assertEquals(MISSING_ALERT, run(ACTIVE, CHECKOUT_REQUEST, TAG_ABSENT));
    }

    @Test
    void repeatedSensorEventsAreIgnored() {
        assertEquals(MISSING_ALERT, run(ACTIVE, TAG_ABSENT, TAG_ABSENT, TAG_ABSENT));
        assertFalse(BagStateMachine.decide(MISSING_ALERT, TAG_ABSENT).changed());
        assertFalse(BagStateMachine.decide(ACTIVE, TAG_PRESENT).changed());
    }

    @Test
    void tamperedIsStickyUntilStaffReset() {
        assertEquals(TAMPERED, run(ACTIVE, TAMPER_DETECTED));
        assertEquals(TAMPERED, run(TAMPERED, TAG_ABSENT, TAG_PRESENT, TAMPER_DETECTED));
        assertEquals(ACTIVE, run(TAMPERED, TAMPER_RESET));
    }

    @Test
    void tamperIsIgnoredAfterApprovalAndCheckout() {
        assertEquals(CHECKOUT_APPROVED, run(CHECKOUT_APPROVED, TAMPER_DETECTED));
        assertEquals(CHECKED_OUT, run(CHECKED_OUT, TAMPER_DETECTED));
    }

    @Test
    void checkedOutIsTerminal() {
        for (BagEvent e : BagEvent.values()) {
            if (e.isSensor()) {
                assertFalse(BagStateMachine.decide(CHECKED_OUT, e).changed(), e + " should be ignored");
            } else {
                assertThrows(IllegalTransitionException.class,
                        () -> BagStateMachine.decide(CHECKED_OUT, e), e + " should be illegal");
            }
        }
    }

    @Test
    void unregisteredBagReactsToNothing() {
        for (BagEvent e : BagEvent.values()) {
            if (e.isSensor()) {
                assertFalse(BagStateMachine.decide(UNREGISTERED, e).changed());
            } else {
                assertThrows(IllegalTransitionException.class,
                        () -> BagStateMachine.decide(UNREGISTERED, e));
            }
        }
    }
}