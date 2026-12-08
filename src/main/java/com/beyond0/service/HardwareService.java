package com.beyond0.service;

import com.beyond0.db.BagRepository;
import com.beyond0.domain.Bag;
import com.beyond0.domain.BagEvent;
import com.beyond0.domain.BagStatus;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

public class HardwareService {
    public record ScanResult(int seen, int recovered, int ignored) {}

    private final BagRepository bags;
    private final BagService bagService;
    private final LongSupplier clock;

    public HardwareService(BagRepository bags, BagService bagService, LongSupplier clock) {
        this.bags = bags;
        this.bagService = bagService;
        this.clock = clock;
    }

    public HardwareService(BagRepository bags, BagService bagService) {
        this(bags, bagService, System::currentTimeMillis);
    }

    /** The reader reports every tag it can currently see. */
    public ScanResult onReaderScan(Collection<String> tagIds) {
        if (tagIds == null) return new ScanResult(0, 0, 0);
        long now = clock.getAsLong();
        int seen = 0, recovered = 0, ignored = 0;

        for (String id : new LinkedHashSet<>(tagIds)) {
            if (id == null || id.isBlank()) continue;
            Optional<Bag> bag = bags.find(id);
            if (bag.isEmpty() || bag.get().journeyId() == null) { ignored++; continue; }   // unknown or unregistered

            bags.touchSeen(id, now);
            seen++;
            if (bag.get().status() == BagStatus.MISSING_ALERT
                    && bagService.apply(id, BagEvent.TAG_PRESENT).changed()) {
                recovered++;
            }
        }
        return new ScanResult(seen, recovered, ignored);
    }

    /** The tamper loop of this bag was broken. */
    public void onTamper(String tagId) {
        if (tagId == null || bags.find(tagId).isEmpty()) throw new PortalException(404, "unknown_tag");
        bagService.apply(tagId, BagEvent.TAMPER_DETECTED);
    }

    public List<Bag> allBags() {
        return bags.listAll();
    }
}