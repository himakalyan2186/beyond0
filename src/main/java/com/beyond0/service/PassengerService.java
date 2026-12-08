package com.beyond0.service;

import com.beyond0.db.*;
import com.beyond0.db.DeviceRepository.DeviceInfo;
import com.beyond0.domain.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.LongSupplier;

public class PassengerService {
    public static final int MAX_BAGS_PER_DEVICE = 4;
    private static final long DEFAULT_COOKIE_SECONDS = 24 * 3600;
    private static final long MIN_COOKIE_SECONDS = 6 * 3600;   // protects against delayed buses
    private static final long END_BUFFER_SECONDS = 3600;

    public enum Landing { RETURNING, REGISTER, CLAIMED, UNKNOWN }

    public record Session(Journey journey, List<Bag> bags) {}
    public record Registration(String token, boolean newToken, Bag bag, Journey journey) {}
    public record BagView(String tagId, String seatNo, String status, boolean tampered, Long lastSeen) {}
    public record StatusView(long journeyId, String route, List<BagView> bags) {}

    private final JourneyRepository journeys;
    private final BagRepository bags;
    private final DeviceRepository devices;
    private final EventRepository events;
    private final BagService bagService;
    private final String busId;
    private final LongSupplier clock;

    public PassengerService(JourneyRepository journeys, BagRepository bags, DeviceRepository devices,
                            EventRepository events, BagService bagService, String busId, LongSupplier clock) {
        this.journeys = journeys;
        this.bags = bags;
        this.devices = devices;
        this.events = events;
        this.bagService = bagService;
        this.busId = busId;
        this.clock = clock;
    }

    public PassengerService(JourneyRepository journeys, BagRepository bags, DeviceRepository devices,
                            EventRepository events, BagService bagService, String busId) {
        this(journeys, bags, devices, events, bagService, busId, System::currentTimeMillis);
    }

    /** Decides where a QR scan should lead. */
    public Landing landing(String tagId, String token) {
        Optional<Bag> found = tagId == null ? Optional.empty() : bags.find(tagId);
        if (found.isEmpty()) return Landing.UNKNOWN;
        Bag bag = found.get();
        if (isStale(bag)) return Landing.REGISTER;

        if (token != null && !token.isBlank() && bag.journeyId() != null) {
            for (DeviceInfo d : devices.findByTokenHash(Tokens.hash(token))) {
                if (d.tagId().equals(tagId) && d.journeyId() == bag.journeyId()) {
                    return Landing.RETURNING;
                }
            }
        }
        return bag.status() == BagStatus.UNREGISTERED ? Landing.REGISTER : Landing.CLAIMED;
    }

    /** Links a bag to this phone. Reuses the phone's token if it already owns bags on this journey. */
    public Registration register(String tagId, String seatRaw, String existingToken) {
        String seat = normaliseSeat(seatRaw);
        if (tagId == null || bags.find(tagId).isEmpty()) throw new PortalException(404, "unknown_tag");

        Journey journey = journeys.findActiveForBus(busId)
                .orElseThrow(() -> new PortalException(409, "no_active_journey"));
                        bags.find(tagId).filter(this::isStale).ifPresent(b -> bags.release(tagId));
        long now = clock.getAsLong();

        String token = null;
        if (existingToken != null && !existingToken.isBlank()) {
            long owned = devices.findByTokenHash(Tokens.hash(existingToken)).stream()
                    .filter(d -> d.journeyId() == journey.id()).count();
            if (owned >= MAX_BAGS_PER_DEVICE) throw new PortalException(409, "too_many_bags");
            if (owned > 0) token = existingToken;
        }
        boolean isNew = token == null;
        if (isNew) token = Tokens.newToken();

        // Atomic: only one phone can win this claim
        if (!bags.register(tagId, journey.id(), seat, now)) {
            throw new PortalException(409, "already_claimed");
        }
        devices.insert(Tokens.hash(token), tagId, journey.id(), now, null);
        events.log(tagId, "REGISTERED", "seat " + seat, now);

        return new Registration(token, isNew, bags.find(tagId).orElseThrow(), journey);
    }

    /**
     * Resolves a token into the bags it controls on a running journey.
     * 401 = unknown token, 410 = journey finished (cookies must be cleared).
     */
    public Session authenticate(String token) {
        if (token == null || token.isBlank()) throw new PortalException(401, "no_session");
        List<DeviceInfo> rows = devices.findByTokenHash(Tokens.hash(token));
        if (rows.isEmpty()) throw new PortalException(401, "no_session");

        Journey journey = null;
        List<Bag> mine = new ArrayList<>();
        for (DeviceInfo d : rows) {
            Optional<Journey> j = journeys.find(d.journeyId());
            if (j.isEmpty() || !"ACTIVE".equals(j.get().status())) continue;
            Optional<Bag> b = bags.find(d.tagId());
            if (b.isPresent() && b.get().journeyId() != null && b.get().journeyId() == d.journeyId()) {
                mine.add(b.get());
                journey = j.get();
            }
        }
        if (mine.isEmpty()) throw new PortalException(410, "journey_completed");
        return new Session(journey, mine);
    }

    public Bag requestCheckout(Session s, String tagId) {
        return command(s, tagId, BagEvent.CHECKOUT_REQUEST);
    }

    public Bag cancelCheckout(Session s, String tagId) {
        return command(s, tagId, BagEvent.CHECKOUT_CANCEL);
    }

    public StatusView status(Session s) {
        List<BagView> views = s.bags().stream()
                .map(b -> new BagView(b.tagId(), b.seatNo(), b.status().name(), b.tampered(), b.lastSeen()))
                .toList();
        return new StatusView(s.journey().id(), s.journey().route(), views);
    }

    /** Cookie lifetime: until the scheduled journey end plus a buffer, never shorter than 6 hours. */
    public long cookieMaxAgeSeconds(Journey journey) {
        if (journey.endTime() == null) return DEFAULT_COOKIE_SECONDS;
        long secs = (journey.endTime() - clock.getAsLong()) / 1000 + END_BUFFER_SECONDS;
        return Math.max(secs, MIN_COOKIE_SECONDS);
    }

    private Bag command(Session s, String tagId, BagEvent event) {
        boolean owns = s.bags().stream().anyMatch(b -> b.tagId().equals(tagId));
        if (!owns) throw new PortalException(403, "not_your_bag");
        try {
            bagService.apply(tagId, event);
        } catch (IllegalTransitionException e) {
            throw new PortalException(409, "invalid_state");
        }
        return bags.find(tagId).orElseThrow();
    }

    private static String normaliseSeat(String raw) {
        if (raw == null) throw new PortalException(400, "invalid_seat");
        String s = raw.trim().toUpperCase(Locale.ROOT);
        if (!s.matches("[A-Z0-9]{1,5}")) throw new PortalException(400, "invalid_seat");
        return s;
    }
        /** True if the bag is still linked to a journey that is no longer running. */
    private boolean isStale(Bag bag) {
        if (bag.journeyId() == null) return false;
        return journeys.find(bag.journeyId())
                .map(j -> !"ACTIVE".equals(j.status()))
                .orElse(true);
    }
}