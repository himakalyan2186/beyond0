package com.beyond0.db;

import com.beyond0.domain.Bag;
import com.beyond0.domain.BagStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseTest {
    Database db;
    JourneyRepository journeys;
    BagRepository bags;
    DeviceRepository devices;
    EventRepository events;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        db = new Database(dir.resolve("test.db").toString());
        journeys = new JourneyRepository(db);
        bags = new BagRepository(db);
        devices = new DeviceRepository(db);
        events = new EventRepository(db);
    }

    @Test
    void newTagStartsUnregistered() {
        assertTrue(bags.addTag("TAG1"));
        assertFalse(bags.addTag("TAG1"), "duplicate tag should be ignored");
        Bag bag = bags.find("TAG1").orElseThrow();
        assertEquals(BagStatus.UNREGISTERED, bag.status());
        assertNull(bag.journeyId());
    }

    @Test
    void onlyFirstClaimWins() {
        bags.addTag("TAG1");
        long j = journeys.create("BUS-1", "Amaravati-Hyderabad", 1000L, null);

        assertTrue(bags.register("TAG1", j, "12A", 2000L));
        assertFalse(bags.register("TAG1", j, "14B", 2001L), "second claim must fail");

        Bag bag = bags.find("TAG1").orElseThrow();
        assertEquals(BagStatus.ACTIVE, bag.status());
        assertEquals("12A", bag.seatNo());
    }

    @Test
    void deviceTokenLookupAndJourneyCleanup() {
        bags.addTag("TAG1");
        long j = journeys.create("BUS-1", "R1", 1000L, null);
        bags.register("TAG1", j, "12A", 2000L);
        devices.insert("hash123", "TAG1", j, 2000L, "ua");

        assertEquals("TAG1", devices.findTagByTokenHash("hash123").orElseThrow());

        journeys.markCompleted(j, 9000L);
        devices.deleteByJourney(j);
        bags.releaseJourney(j);

        assertTrue(devices.findTagByTokenHash("hash123").isEmpty());
        assertEquals(BagStatus.UNREGISTERED, bags.find("TAG1").orElseThrow().status());
        assertEquals("COMPLETED", journeys.find(j).orElseThrow().status());
    }

    @Test
    void eventsAreLoggedNewestFirst() {
        events.log("TAG1", "REGISTERED", "seat 12A", 1000L);
        events.log("TAG1", "MISSING", "not seen 15s", 2000L);
        var list = events.recent(10);
        assertEquals(2, list.size());
        assertEquals("MISSING", list.get(0).type());
    }
}