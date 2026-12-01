package com.beyond0.service;

public class PortalException extends RuntimeException {
    private final int status;
    private final String code;

    public PortalException(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public int status() { return status; }
    public String code() { return code; }
}