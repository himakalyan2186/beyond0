package com.beyond0.domain;

public enum BagEvent {
    // Commands: illegal use is an error
    CHECKOUT_REQUEST(false),
    CHECKOUT_APPROVE(false),
    CHECKOUT_CANCEL(false),
    TAMPER_RESET(false),

    // Sensor events: if they don't apply, they are ignored
    TAG_ABSENT(true),
    TAG_PRESENT(true),
    TAMPER_DETECTED(true);

    private final boolean sensor;

    BagEvent(boolean sensor) { this.sensor = sensor; }

    public boolean isSensor() { return sensor; }
}