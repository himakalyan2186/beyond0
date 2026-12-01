package com.beyond0.domain;

public record EventRecord(
        long id,
        String tagId,
        String type,
        long timestamp,
        String details) {}