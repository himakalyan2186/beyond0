package com.beyond0.service;

import com.beyond0.db.*;
import com.beyond0.domain.*;

import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

public class StaffService {
    public static final int MAX_RELOAD_MINUTES = 30;

    public record Dashboard(Journey journey, boolean reloadActive, Long reloadUntil,
                            int alertCount, List<Bag> bags, List<EventRecord> events, long serverTime) {}

    private final JourneyRepository journeys;
    private final BagRepository bags;
    private final DeviceRepository devices;
    private final ReloadRepository reloads;
    private final EventRepository events;
    private final BagService bagService;
    private final String busId;
    private final LongSupplier clock;

    public StaffService(JourneyRepository journeys, BagRepository bags, DeviceRepository devices,
                        ReloadRepository reloads, EventRepository events, BagService bagService,
                        String busId, LongSupplier clock) {
        this.journeys = journeys;
        this.bags = bags;
        this.devices = devices;
        this.reloads = reloads;
        this.events = events;
        this.bagService = bagService;
        this.busId = busId;
        this.clock = clock;
    }

    public StaffService(JourneyRepository journeys, BagRepository bags, DeviceRepository devices,
                        ReloadRepository reloads, EventRepository events, BagService bagService, String busId) {
        this(journeys, bags, devices, reloads, events, bagService, busId, System::currentTimeMillis);
    }

    public void startJourney(String route, Integer expectedMinutes) {
        if (journeys.findActiveForBus(busId).isPresent()) throw new PortalException(409, "journey_already_active");
        long now = clock.getAsLong();

        String cleanRoute = route == null ? "" : route.trim();
        if (cleanRoute.length() > 80) throw new PortalException(400, "invalid_route");

        Long endTime = null;
        if (expectedMinutes != null) {
            if (expectedMinutes < 1 || expectedMinutes > 3000) throw new PortalException(400, "invalid_duration");
            endTime = now + expectedMinutes * 60_000L;
        }
        long id = journeys.create(busId, cleanRoute.isEmpty() ? null : cleanRoute, now, endTime);
        events.log(null, "JOURNEY_STARTED", "journey " + id, now);
    }

    /** Completes the journey and frees every bag. Passengers' cookies are cleared on their next poll. */
    public void endJourney() {
        Journey j = activeOrThrow();
        long now = clock.getAsLong();
        reloads.stopAll(j.id(), now);
        journeys.markCompleted(j.id(), now);
        bags.releaseJourney(j.id());
        events.log(null, "JOURNEY_ENDED", "journey " + j.id(), now);
    }

    public void approveCheckout(String tagId) {
        ownedBag(tagId);
        applyCommand(tagId, BagEvent.CHECKOUT_APPROVE);
    }

    public void resetTamper(String tagId) {
        ownedBag(tagId);
        applyCommand(tagId, BagEvent.TAMPER_RESET);
    }

    public void startReload(Integer minutes) {
        Journey j = activeOrThrow();
        if (minutes == null || minutes < 1 || minutes > MAX_RELOAD_MINUTES) {
            throw new PortalException(400, "invalid_minutes");
        }
        long now = clock.getAsLong();
        reloads.start(j.id(), now, now + minutes * 60_000L, "staff");
        events.log(null, "RELOAD_STARTED", minutes + " min", now);
    }

    public void stopReload() {
        Journey j = activeOrThrow();
        long now = clock.getAsLong();
        reloads.stopAll(j.id(), now);
        events.log(null, "RELOAD_STOPPED", "by staff", now);
    }

    /** Lost phone or wrong seat: unlink the bag so a phone can claim it again. */
    public void releaseBag(String tagId) {
        if (tagId == null || bags.find(tagId).isEmpty()) throw new PortalException(404, "unknown_tag");
        bags.release(tagId);
        devices.deleteByTag(tagId);
        events.log(tagId, "BAG_RELEASED", "by staff", clock.getAsLong());
    }

    public Dashboard dashboard() {
        long now = clock.getAsLong();
        Optional<Journey> j = journeys.findActiveForBus(busId);
        List<Bag> list = j.map(x -> bags.listByJourney(x.id())).orElse(List.of());
        Optional<Long> until = j.flatMap(x -> reloads.activeUntil(x.id(), now));
        int alerts = (int) list.stream()
                .filter(b -> b.status() == BagStatus.MISSING_ALERT || b.status() == BagStatus.TAMPERED)
                .count();
                return new Dashboard(j.orElse(null), until.isPresent(), until.orElse(null), alerts, list,
                events.recent(30), now);
    }

    private Journey activeOrThrow() {
        return journeys.findActiveForBus(busId).orElseThrow(() -> new PortalException(409, "no_active_journey"));
    }

    private Bag ownedBag(String tagId) {
        Journey j = activeOrThrow();
        Bag b = (tagId == null ? Optional.<Bag>empty() : bags.find(tagId))
                .orElseThrow(() -> new PortalException(404, "unknown_tag"));
        if (b.journeyId() == null || b.journeyId() != j.id()) throw new PortalException(404, "bag_not_on_journey");
        return b;
    }

    private void applyCommand(String tagId, BagEvent event) {
        try {
            bagService.apply(tagId, event);
        } catch (IllegalTransitionException e) {
            throw new PortalException(409, "invalid_state");
        }
    }
}