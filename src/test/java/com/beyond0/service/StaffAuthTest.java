package com.beyond0.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.*;

class StaffAuthTest {
    long now = 1_000L;
    StaffAuth auth = new StaffAuth("4321", () -> now);

    private void assertPortal(int status, String code, Executable ex) {
        PortalException e = assertThrows(PortalException.class, ex);
        assertEquals(status, e.status());
        assertEquals(code, e.code());
    }

    @Test
    void correctPinGivesWorkingSession() {
        String token = auth.login("4321", "10.0.0.5");
        assertDoesNotThrow(() -> auth.requireStaff(token));
    }

    @Test
    void wrongPinIsRejected() {
        assertPortal(401, "wrong_pin", () -> auth.login("0000", "10.0.0.5"));
        assertPortal(401, "wrong_pin", () -> auth.login(null, "10.0.0.5"));
    }

    @Test
    void missingOrFakeSessionIsRejected() {
        assertPortal(401, "staff_login_required", () -> auth.requireStaff(null));
        assertPortal(401, "staff_login_required", () -> auth.requireStaff("fake"));
    }

    @Test
    void repeatedFailuresLockOnlyThatAddress() {
        for (int i = 0; i < 5; i++) {
            assertThrows(PortalException.class, () -> auth.login("0000", "10.0.0.5"));
        }
        assertPortal(429, "too_many_attempts", () -> auth.login("4321", "10.0.0.5"));
        assertDoesNotThrow(() -> auth.login("4321", "10.0.0.9"));      // another phone is fine

        now += 61_000;
        assertDoesNotThrow(() -> auth.login("4321", "10.0.0.5"));      // lock expired
    }

    @Test
    void sessionsExpireAndLogoutWorks() {
        String token = auth.login("4321", "10.0.0.5");
        auth.logout(token);
        assertPortal(401, "staff_login_required", () -> auth.requireStaff(token));

        String second = auth.login("4321", "10.0.0.5");
        now += 13L * 3600 * 1000;
        assertPortal(401, "staff_login_required", () -> auth.requireStaff(second));
    }
}