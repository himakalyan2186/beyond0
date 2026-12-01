package com.beyond0.domain;

public record Bag(
        String tagId,
        Long journeyId,        // null until registered
        String seatNo,         // null until registered
        BagStatus status,
        boolean tampered,
        Long lastSeen,         // epoch millis, null if never seen
        Long registeredAt) {}