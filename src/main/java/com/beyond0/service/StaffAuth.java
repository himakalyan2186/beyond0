package com.beyond0.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public class StaffAuth {
    private static final long SESSION_MS = 12L * 3600 * 1000;
    private static final int MAX_FAILURES = 5;
    private static final long LOCK_MS = 60_000;

    private final byte[] pin;
    private final LongSupplier clock;
    private final Map<String, Long> sessions = new ConcurrentHashMap<>();     // token hash -> expiry
    private final Map<String, long[]> attempts = new HashMap<>();              // ip -> {failures, lockedUntil}

    public StaffAuth(String pin, LongSupplier clock) {
        this.pin = pin.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    public StaffAuth(String pin) {
        this(pin, System::currentTimeMillis);
    }

    /** Returns a session token if the PIN is right. Locks out an address after repeated failures. */
    public synchronized String login(String attempt, String ip) {
        long now = clock.getAsLong();
        long[] a = attempts.computeIfAbsent(ip, k -> new long[2]);
        if (now < a[1]) throw new PortalException(429, "too_many_attempts");

        byte[] given = attempt == null ? new byte[0] : attempt.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(pin, given)) {
            if (++a[0] >= MAX_FAILURES) {
                a[0] = 0;
                a[1] = now + LOCK_MS;
            }
            throw new PortalException(401, "wrong_pin");
        }
        a[0] = 0;
        String token = Tokens.newToken();
        sessions.put(Tokens.hash(token), now + SESSION_MS);
        return token;
    }

    public void requireStaff(String token) {
        if (token == null || token.isBlank()) throw new PortalException(401, "staff_login_required");
        String h = Tokens.hash(token);
        Long expires = sessions.get(h);
        if (expires == null || expires < clock.getAsLong()) {
            sessions.remove(h);
            throw new PortalException(401, "staff_login_required");
        }
    }

    public void logout(String token) {
        if (token != null) sessions.remove(Tokens.hash(token));
    }
}