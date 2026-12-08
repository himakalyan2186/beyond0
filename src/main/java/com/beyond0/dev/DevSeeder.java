package com.beyond0.dev;

import com.beyond0.db.BagRepository;

public final class DevSeeder {
    private DevSeeder() {}

    public static void seed(BagRepository bags, int tagCount) {
        for (int i = 1; i <= tagCount; i++) {
            bags.addTag(String.format("TAG%03d", i));
        }
        System.out.println("Seeded " + tagCount + " tags (TAG001...). Start a journey via the staff API first.");
    }
}