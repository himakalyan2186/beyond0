package com.beyond0.service;

import com.beyond0.db.*;
import com.beyond0.domain.BagEvent;
import com.beyond0.domain.BagStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StaffServiceTest {
    JourneyRepository journeys;
    BagRepository bags;
    DeviceRepository devices;
    BagService bagService;
    StaffService staff;
    PassengerService passengers;
    long now = 1_000_000L;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        Database db = new Database(dir.resolve("t.db").toString());
        journeys = new JourneyRepository(db);
        bags = new BagRepository(db);
        devices = new DeviceRepository(db);
        EventRepository events = new EventRepository(db);
        ReloadRepository reloads = new ReloadRepository(db);
        bagService = new BagService(bags, events, () -> now);
        staff = new StaffService(journeys, bags, devices, reloads, events, bagService, "BUS-1", () -> now);
        passengers = new PassengerService(journeys, bags, devices, events, bagService, "BUS-1", () -> now);

        bags.addTag("TAG1");
        bags.addTag("TAG2");
    }

    private void assertPortal(int status, String code, Executable ex) {
        PortalException e = assertThrows(PortalException.class, ex);
        assertEquals(status, e.status());
        assertEquals(code, e.code());
    }

    private BagStatus status(String tag) {
        return bags.find(tag).orElseThrow().status();
    }

    @Test
    void onlyOneJourneyAtATime() {
        staff.startJourney("R1", 60);
        assertNotNull(staff.dashboard().journey());
        assertPortal(409, "journey_already_active", () -> staff.startJourney("R2", 60));
    }

    @Test
    void invalidJourneyInputIsRejected() {
        assertPortal(400, "invalid_duration", () -> staff.startJourney("R1", 0));
        assertPortal(409, "no_active_journey", () -> staff.endJourney());
    }

    @Test
    void approveCheckoutFollowsThePassengerRequest() {
        staff.startJourney("R1", 60);
        var reg = passengers.register("TAG1", "12A", null);

        assertPortal(409, "invalid_state", () -> staff.approveCheckout("TAG1"));     // nothing requested yet
        passengers.requestCheckout(passengers.authenticate(reg.token()), "TAG1");
        staff.approveCheckout("TAG1");

        assertEquals(BagStatus.CHECKOUT_APPROVED, status("TAG1"));
        assertPortal(404, "unknown_tag", () -> staff.approveCheckout("NOPE"));
        assertPortal(404, "bag_not_on_journey", () -> staff.approveCheckout("TAG2"));
    }

    @Test
    void endingTheJourneyReleasesBagsAndEndsPassengerSessions() {
        staff.startJourney("R1", 60);
        var reg = passengers.register("TAG1", "12A", null);

        staff.endJourney();

        assertEquals(BagStatus.UNREGISTERED, status("TAG1"));
        assertPortal(410, "journey_completed", () -> passengers.authenticate(reg.token()));
        assertNull(staff.dashboard().journey());
        assertDoesNotThrow(() -> staff.startJourney("R2", 60));       // a new journey can begin
    }

    @Test
    void reloadWindowStartsAndStops() {
        staff.startJourney("R1", 60);

        staff.startReload(5);
        assertTrue(staff.dashboard().reloadActive());

        staff.stopReload();
        assertFalse(staff.dashboard().reloadActive());

        assertPortal(400, "invalid_minutes", () -> staff.startReload(0));
        assertPortal(400, "invalid_minutes", () -> staff.startReload(31));
    }

    @Test
    void releasedBagCanBeClaimedByAnotherPhone() {
        staff.startJourney("R1", 60);
        var phoneA = passengers.register("TAG1", "12A", null);

        staff.releaseBag("TAG1");

        assertPortal(401, "no_session", () -> passengers.authenticate(phoneA.token()));
        assertDoesNotThrow(() -> passengers.register("TAG1", "12A", null));
    }

    @Test
    void tamperResetOnlyWorksOnTamperedBags() {
        staff.startJourney("R1", 60);
        passengers.register("TAG1", "12A", null);

        assertPortal(409, "invalid_state", () -> staff.resetTamper("TAG1"));
        bagService.apply("TAG1", BagEvent.TAMPER_DETECTED);
        assertEquals(1, staff.dashboard().alertCount());

        staff.resetTamper("TAG1");
        assertEquals(BagStatus.ACTIVE, status("TAG1"));
        assertEquals(0, staff.dashboard().alertCount());
    }
        @Test
    void dashboardCarriesTheHubClock() {
        assertEquals(now, staff.dashboard().serverTime());
    }
}