package com.beyond0.domain;

public record Journey(
        long id,
        String busId,
        String route,
        long startTime,
        Long endTime,          // scheduled end
        String status) {}      // ACTIVE or COMPLETED