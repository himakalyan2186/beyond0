package com.beyond0.service;

import com.beyond0.db.BagRepository;
import com.beyond0.db.JourneyRepository;
import com.beyond0.db.ReloadRepository;
import com.beyond0.domain.Bag;
import com.beyond0.domain.BagEvent;
import com.beyond0.domain.Journey;
import com.beyond0.domain.MissingPolicy;

import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

public class MissingBagMonitor {
    private final JourneyRepository journeys;
    private final BagRepository bags;
    private final ReloadRepository reloads;
    private final BagService bagService;
    private final String busId;
    private final long thresholdMs;
    private final LongSupplier clock;
    private final long startedAt;
    private ScheduledExecutorService scheduler;

    public MissingBagMonitor(JourneyRepository journeys, BagRepository bags, ReloadRepository reloads,
                             BagService bagService, String busId, long thresholdMs, LongSupplier clock) {
        this.journeys = journeys;
        this.bags = bags;
        this.reloads = reloads;
        this.bagService = bagService;
        this.busId = busId;
        this.thresholdMs = thresholdMs;
        this.clock = clock;
        this.startedAt = clock.getAsLong();
    }

    public MissingBagMonitor(JourneyRepository journeys, BagRepository bags, ReloadRepository reloads,
                             BagService bagService, String busId, long thresholdMs) {
        this(journeys, bags, reloads, bagService, busId, thresholdMs, System::currentTimeMillis);
    }

    public synchronized void start(long periodMs) {
        if (scheduler != null) return;
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "missing-bag-monitor");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(() -> {
            // An uncaught exception would silently cancel all future runs, so catch everything.
            try {
                checkOnce();
            } catch (Exception e) {
                System.err.println("Monitor pass failed: " + e);
            }
        }, periodMs, periodMs, TimeUnit.MILLISECONDS);
    }

    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    /** One pass over the running journey. Returns how many bags changed state. */
    public int checkOnce() {
        long now = clock.getAsLong();
        if (now - startedAt < thresholdMs) return 0;     // grace period after a hub restart

        Optional<Journey> journey = journeys.findActiveForBus(busId);
        if (journey.isEmpty()) return 0;

        boolean reloadActive = reloads.activeUntil(journey.get().id(), now).isPresent();
        int changed = 0;
        for (Bag bag : bags.listByJourney(journey.get().id())) {
            if (MissingPolicy.shouldEmitAbsent(bag, now, thresholdMs, reloadActive)
                    && bagService.apply(bag.tagId(), BagEvent.TAG_ABSENT).changed()) {
                changed++;
            }
        }
        return changed;
    }
}