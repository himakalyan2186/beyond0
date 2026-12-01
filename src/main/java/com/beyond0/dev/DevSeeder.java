package com.beyond0.dev;

import com.beyond0.db.BagRepository;
import com.beyond0.db.JourneyRepository;

public final class DevSeeder {
    private DevSeeder() {}

    public static void seed(JourneyRepository journeys, BagRepository bags, String busId, int tagCount) {
        if (journeys.findActiveForBus(busId).isEmpty()) {
            journeys.create(busId, "Dev Route", System.currentTimeMillis(), null);
        }
        for (int i = 1; i <= tagCount; i++) {
            bags.addTag(String.format("TAG%03d", i));
        }
        System.out.println("Seeded. Try: http://localhost:8080/t/TAG001");
    }
}