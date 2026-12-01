package com.beyond0.domain;

public class IllegalTransitionException extends RuntimeException {
    public IllegalTransitionException(BagStatus from, BagEvent event) {
        super("Event " + event + " is not allowed while bag is " + from);
    }
}