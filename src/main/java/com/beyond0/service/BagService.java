package com.beyond0.service;

import com.beyond0.db.BagRepository;
import com.beyond0.db.EventRepository;
import com.beyond0.domain.*;

import java.util.function.LongSupplier;

public class BagService {
    private final BagRepository bags;
    private final EventRepository events;
    private final LongSupplier clock;   // epoch millis; injectable for tests

    public BagService(BagRepository bags, EventRepository events, LongSupplier clock) {
        this.bags = bags;
        this.events = events;
        this.clock = clock;
    }

    public BagService(BagRepository bags, EventRepository events) {
        this(bags, events, System::currentTimeMillis);
    }

    /** Applies an event to a bag. Returns the transition (check .changed() to see if anything happened). */
    public Transition apply(String tagId, BagEvent event) {
        for (int attempt = 0; attempt < 3; attempt++) {
            Bag bag = bags.find(tagId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown tag " + tagId));

            Transition t = BagStateMachine.decide(bag.status(), event);
            if (!t.changed()) return t;

            if (bags.compareAndSetStatus(tagId, t.from(), t.to())) {
                if (t.to() == BagStatus.TAMPERED) bags.setTampered(tagId, true);
                if (t.from() == BagStatus.TAMPERED) bags.setTampered(tagId, false);
                events.log(tagId, event.name(), t.from() + " -> " + t.to(), clock.getAsLong());
                return t;
            }
            // Someone else changed the bag between our read and write: re-read and retry.
        }
        throw new IllegalStateException("Bag " + tagId + " is changing too quickly, try again");
    }
}