package com.beyond0.service;

import com.beyond0.db.*;
import com.beyond0.domain.BagStatus;
import com.beyond0.domain.Journey;
import com.beyond0.service.PassengerService.Landing;
import com.beyond0.service.PassengerService.Registration;
import com.beyond0.service.PassengerService.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PassengerServiceTest {
    static final String BUS = "BUS-1";

    JourneyRepository journeys;
    BagRepository bags;
    DeviceRepository devices;
    PassengerService service;
    long journeyId;
    long now = 1_000_000L;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        Database db = new Database(dir.resolve("t.db").toString());
        journeys = new JourneyRepository(db);
        bags = new BagRepository(db);
        devices = new DeviceRepository(db);
        EventRepository events = new EventRepository(db);
        BagService bagService = new BagService(bags, events, () -> now);
        service = new PassengerService(journeys, bags, devices, events, bagService, BUS, () -> now);

        journeyId = journeys.create(BUS, "R1", now, null);
        for (int i = 1; i <= 6; i++) bags.addTag("TAG" + i);
    }

    private void assertPortal(int status, String code, Executable ex) {
        PortalException e = assertThrows(PortalException.class, ex);
        assertEquals(status, e.status());
        assertEquals(code, e.code());
    }

    @Test
    void landingDecisions() {
        assertEquals(Landing.UNKNOWN, service.landing("NOPE", null));
        assertEquals(Landing.REGISTER, service.landing("TAG1", null));

        Registration r = service.register("TAG1", "12A", null);
        assertEquals(Landing.RETURNING, service.landing("TAG1", r.token()));
        assertEquals(Landing.CLAIMED, service.landing("TAG1", null));
        assertEquals(Landing.CLAIMED, service.landing("TAG1", "someothertoken"));
    }

    @Test
    void registerActivatesBagAndStoresOnlyTokenHash() {
        Registration r = service.register("TAG1", "12a", null);

        assertTrue(r.newToken());
        assertEquals("12A", r.bag().seatNo());
        assertEquals(BagStatus.ACTIVE, bags.find("TAG1").orElseThrow().status());
        assertEquals(1, devices.findByTokenHash(Tokens.hash(r.token())).size());
        assertTrue(devices.findByTokenHash(r.token()).isEmpty(), "raw token must not be stored");
    }

    @Test
    void secondPhoneCannotClaimSameBag() {
        service.register("TAG1", "12A", null);
        assertPortal(409, "already_claimed", () -> service.register("TAG1", "14B", null));
    }

    @Test
    void invalidInputsAreRejected() {
        assertPortal(400, "invalid_seat", () -> service.register("TAG1", "  ", null));
        assertPortal(400, "invalid_seat", () -> service.register("TAG1", "TOOLONG1", null));
        assertPortal(400, "invalid_seat", () -> service.register("TAG1", "1 2", null));
        assertPortal(404, "unknown_tag", () -> service.register("NOPE", "12A", null));
    }

    @Test
    void registeringWithoutRunningJourneyFails() {
        journeys.markCompleted(journeyId, now);
        assertPortal(409, "no_active_journey", () -> service.register("TAG1", "12A", null));
    }

    @Test
    void onePhoneCanOwnSeveralBagsUpToTheLimit() {
        Registration r1 = service.register("TAG1", "12A", null);
        Registration r2 = service.register("TAG2", "12A", r1.token());
        assertFalse(r2.newToken());
        assertEquals(r1.token(), r2.token());
        assertEquals(2, service.authenticate(r1.token()).bags().size());

        service.register("TAG3", "12A", r1.token());
        service.register("TAG4", "12A", r1.token());
        assertPortal(409, "too_many_bags", () -> service.register("TAG5", "12A", r1.token()));
        assertEquals(BagStatus.UNREGISTERED, bags.find("TAG5").orElseThrow().status());
    }

    @Test
    void authenticateRejectsUnknownTokens() {
        assertPortal(401, "no_session", () -> service.authenticate(null));
        assertPortal(401, "no_session", () -> service.authenticate("garbage"));
    }

    @Test
    void finishedJourneyInvalidatesTheSession() {
        Registration r = service.register("TAG1", "12A", null);
        assertEquals(1, service.authenticate(r.token()).bags().size());

        journeys.markCompleted(journeyId, now);
        assertPortal(410, "journey_completed", () -> service.authenticate(r.token()));

        bags.releaseJourney(journeyId);
        assertPortal(410, "journey_completed", () -> service.authenticate(r.token()));
    }

    @Test
    void oldTokenCannotControlBagReusedOnNewJourney() {
        Registration old = service.register("TAG1", "12A", null);
        journeys.markCompleted(journeyId, now);
        bags.releaseJourney(journeyId);

        journeys.create(BUS, "R2", now, null);
        service.register("TAG1", "3C", null);                       // a new passenger
        assertPortal(410, "journey_completed", () -> service.authenticate(old.token()));
    }

    @Test
    void checkoutRequestRespectsOwnershipAndState() {
        Registration a = service.register("TAG1", "1A", null);
        service.register("TAG2", "2B", null);
        Session sa = service.authenticate(a.token());

        service.requestCheckout(sa, "TAG1");
        assertEquals(BagStatus.CHECKOUT_REQUESTED, bags.find("TAG1").orElseThrow().status());

        assertPortal(403, "not_your_bag", () -> service.requestCheckout(sa, "TAG2"));
        assertPortal(409, "invalid_state", () -> service.requestCheckout(sa, "TAG1"));

        service.cancelCheckout(sa, "TAG1");
        assertEquals(BagStatus.ACTIVE, bags.find("TAG1").orElseThrow().status());
        assertPortal(409, "invalid_state", () -> service.cancelCheckout(sa, "TAG1"));
    }

    @Test
    void cookieLifetimeFollowsJourneyEnd() {
        Journey open = new Journey(1, BUS, "R", now, null, "ACTIVE");
        Journey soon = new Journey(1, BUS, "R", now, now + 3_600_000L, "ACTIVE");
        Journey far = new Journey(1, BUS, "R", now, now + 30L * 3_600_000L, "ACTIVE");

        assertEquals(24 * 3600, service.cookieMaxAgeSeconds(open));
        assertEquals(6 * 3600, service.cookieMaxAgeSeconds(soon));      // floor for delayed buses
        assertEquals(31 * 3600, service.cookieMaxAgeSeconds(far));      // end + 1 hour buffer
    }
}