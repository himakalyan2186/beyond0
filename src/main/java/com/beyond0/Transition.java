package com.beyond0.domain;

public record Transition(BagStatus from, BagStatus to) {
    public boolean changed() { return from != to; }
}