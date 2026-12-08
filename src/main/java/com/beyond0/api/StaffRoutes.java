package com.beyond0.api;

import com.beyond0.service.StaffAuth;
import com.beyond0.service.StaffService;
import io.javalin.Javalin;

import java.util.Map;

public class StaffRoutes {
    public record LoginRequest(String pin) {}
    public record StartJourneyRequest(String route, Integer expectedMinutes) {}
    public record ReloadRequest(Integer minutes) {}

    private static final int STAFF_COOKIE_SECONDS = 12 * 3600;

    private final StaffAuth auth;
    private final StaffService staff;

    public StaffRoutes(StaffAuth auth, StaffService staff) {
        this.auth = auth;
        this.staff = staff;
    }

    public void mount(Javalin app) {
        app.post("/api/staff/login", ctx -> {
            LoginRequest req = ctx.bodyAsClass(LoginRequest.class);
            String token = auth.login(req.pin(), ctx.ip());
            Cookies.set(ctx, Cookies.STAFF, token, STAFF_COOKIE_SECONDS, true);
            ctx.json(Map.of("ok", true));
        });

        // Everything else under /api/staff needs a valid staff session
        app.before("/api/staff/*", ctx -> {
            if (!ctx.path().equals("/api/staff/login")) auth.requireStaff(ctx.cookie(Cookies.STAFF));
        });

        app.post("/api/staff/logout", ctx -> {
            auth.logout(ctx.cookie(Cookies.STAFF));
            Cookies.clear(ctx, Cookies.STAFF);
            ctx.json(Map.of("ok", true));
        });

        app.get("/api/staff/dashboard", ctx -> ctx.json(staff.dashboard()));

        app.post("/api/staff/journey/start", ctx -> {
            StartJourneyRequest r = ctx.bodyAsClass(StartJourneyRequest.class);
            staff.startJourney(r.route(), r.expectedMinutes());
            ctx.status(201).json(staff.dashboard());
        });
        app.post("/api/staff/journey/end", ctx -> {
            staff.endJourney();
            ctx.json(staff.dashboard());
        });
        app.post("/api/staff/checkout/approve", ctx -> {
            staff.approveCheckout(ctx.bodyAsClass(PassengerRoutes.TagRequest.class).tagId());
            ctx.json(staff.dashboard());
        });
        app.post("/api/staff/reload/start", ctx -> {
            staff.startReload(ctx.bodyAsClass(ReloadRequest.class).minutes());
            ctx.json(staff.dashboard());
        });
        app.post("/api/staff/reload/stop", ctx -> {
            staff.stopReload();
            ctx.json(staff.dashboard());
        });
        app.post("/api/staff/tamper/reset", ctx -> {
            staff.resetTamper(ctx.bodyAsClass(PassengerRoutes.TagRequest.class).tagId());
            ctx.json(staff.dashboard());
        });
        app.post("/api/staff/bag/release", ctx -> {
            staff.releaseBag(ctx.bodyAsClass(PassengerRoutes.TagRequest.class).tagId());
            ctx.json(staff.dashboard());
        });
    }
}