package com.beyond0.service;

import com.beyond0.db.*;
import com.beyond0.domain.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BagServiceTest {
    BagRepository bags;
    EventRepository events;
    BagService service;
    long now = 1_000L;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        Database db = new Database(dir.resolve("test.db").toString());
        bags = new BagRepository(db);
        events = new EventRepository(db);
        JourneyRepository journeys = new JourneyRepository(db);
        service = new BagService(bags, events, () -> now);

        long j = journeys.create("BUS-1", "R1", 0L, null);
        bags.addTag("TAG1");
        bags.register("TAG1", j, "12A", 500L);
    }

    @Test
    void checkoutFlowUpdatesDatabaseAndLogsEvents() {
        service.apply("TAG1", BagEvent.CHECKOUT_REQUEST);
        service.apply("TAG1", BagEvent.CHECKOUT_APPROVE);
        service.apply("TAG1", BagEvent.TAG_ABSENT);

        assertEquals(BagStatus.CHECKED_OUT, bags.find("TAG1").orElseThrow().status());
        assertEquals(3, events.recent(10).size());
    }

    @Test
    void illegalCommandThrowsAndChangesNothing() {
        assertThrows(IllegalTransitionException.class,
                () -> service.apply("TAG1", BagEvent.CHECKOUT_APPROVE));
        assertEquals(BagStatus.ACTIVE, bags.find("TAG1").orElseThrow().status());
        assertTrue(events.recent(10).isEmpty());
    }

    @Test
    void ignoredSensorEventDoesNotLog() {
        Transition t = service.apply("TAG1", BagEvent.TAG_PRESENT);
        assertFalse(t.changed());
        assertTrue(events.recent(10).isEmpty());
    }

    @Test
    void tamperSetsFlagAndResetClearsIt() {
        service.apply("TAG1", BagEvent.TAMPER_DETECTED);
        Bag tampered = bags.find("TAG1").orElseThrow();
        assertEquals(BagStatus.TAMPERED, tampered.status());
        assertTrue(tampered.tampered());

        service.apply("TAG1", BagEvent.TAMPER_RESET);
        Bag reset = bags.find("TAG1").orElseThrow();
        assertEquals(BagStatus.ACTIVE, reset.status());
        assertFalse(reset.tampered());
    }

    @Test
    void unknownTagIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.apply("NOPE", BagEvent.TAG_ABSENT));
    }
}