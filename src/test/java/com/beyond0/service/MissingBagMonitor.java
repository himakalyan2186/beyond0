package com.beyond0.service;

import com.beyond0.db.*;
import com.beyond0.domain.BagEvent;
import com.beyond0.domain.BagStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MissingBagMonitorTest {
    static final long THRESHOLD = 15_000;

    JourneyRepository journeys;
    BagRepository bags;
    ReloadRepository reloads;
    BagService bagService;
    HardwareService hardware;
    MissingBagMonitor monitor;
    long journeyId;
    long now = 1_000L;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        Database db = new Database(dir.resolve("t.db").toString());
        journeys = new JourneyRepository(db);
        bags = new BagRepository(db);
        reloads = new ReloadRepository(db);
        bagService = new BagService(bags, new EventRepository(db), () -> now);
        hardware = new HardwareService(bags, bagService, () -> now);
        monitor = new MissingBagMonitor(journeys, bags, reloads, bagService, "BUS-1", THRESHOLD, () -> now);

        journeyId = journeys.create("BUS-1", "R1", now, null);
        bags.addTag("TAG1");
        bags.register("TAG1", journeyId, "12A", now);     // last seen = 1000
    }

    private BagStatus status() {
        return bags.find("TAG1").orElseThrow().status();
    }

    @Test
    void silentBagBecomesMissingOnlyAfterThreshold() {
        now = 1_000 + 10_000;
        assertEquals(0, monitor.checkOnce());
        assertEquals(BagStatus.ACTIVE, status());

        now = 1_000 + 16_000;
        assertEquals(1, monitor.checkOnce());
        assertEquals(BagStatus.MISSING_ALERT, status());
        assertEquals(0, monitor.checkOnce(), "no repeated alert");
    }

    @Test
    void readerScanRecoversAMissingBag() {
        now = 17_000;
        monitor.checkOnce();
        assertEquals(BagStatus.MISSING_ALERT, status());

        var result = hardware.onReaderScan(List.of("TAG1", "UNKNOWN"));
        assertEquals(1, result.seen());
        assertEquals(1, result.recovered());
        assertEquals(1, result.ignored());
        assertEquals(BagStatus.ACTIVE, status());
        assertEquals(17_000L, bags.find("TAG1").orElseThrow().lastSeen());
    }

    @Test
    void reloadModeSuppressesAlertsUntilItEnds() {
        reloads.start(journeyId, now, now + 300_000, "test");

        now = 17_000;
        assertEquals(0, monitor.checkOnce());
        assertEquals(BagStatus.ACTIVE, status());

        now = 1_000 + 400_000;                       // window over, bag never returned
        assertEquals(1, monitor.checkOnce());
        assertEquals(BagStatus.MISSING_ALERT, status());
    }

    @Test
    void approvedBagLeavingIsCheckedOutWithoutAlert() {
        bagService.apply("TAG1", BagEvent.CHECKOUT_REQUEST);
        bagService.apply("TAG1", BagEvent.CHECKOUT_APPROVE);

        now = 17_000;
        monitor.checkOnce();
        assertEquals(BagStatus.CHECKED_OUT, status());
    }

    @Test
    void freshlyRestartedMonitorWaitsBeforeAlerting() {
        now = 100_000;                               // bag last seen long ago, hub just rebooted
        MissingBagMonitor restarted = new MissingBagMonitor(
                journeys, bags, reloads, bagService, "BUS-1", THRESHOLD, () -> now);

        assertEquals(0, restarted.checkOnce());
        assertEquals(BagStatus.ACTIVE, status());

        now = 100_000 + 16_000;
        assertEquals(1, restarted.checkOnce());
    }

    @Test
    void nothingHappensWithoutARunningJourney() {
        journeys.markCompleted(journeyId, now);
        now = 100_000;
        assertEquals(0, monitor.checkOnce());
    }
}      