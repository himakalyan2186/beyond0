package com.beyond0.api;

import com.beyond0.domain.Bag;
import com.beyond0.service.PassengerService;
import com.beyond0.service.PassengerService.Landing;
import com.beyond0.service.PassengerService.Registration;
import com.beyond0.service.PassengerService.Session;
import com.beyond0.service.PortalException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import io.javalin.http.Context;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PassengerRoutes {
    public record RegisterRequest(String tagId, String seatNo) {}
    public record TagRequest(String tagId) {}

    private final PassengerService service;
    private final ObjectMapper mapper = new ObjectMapper();

    public PassengerRoutes(PassengerService service) {
        this.service = service;
    }

    public void mount(Javalin app) {
        app.get("/t/{tagId}", this::landing);
        app.post("/api/register", this::registerBag);
        app.get("/api/status", this::status);
        app.post("/api/checkout", ctx -> command(ctx, true));
        app.post("/api/checkout/cancel", ctx -> command(ctx, false));

        app.exception(PortalException.class, (e, ctx) -> {
            // Passenger session invalid or journey over: wipe passenger cookies (including the HttpOnly one)
            if ("no_session".equals(e.code()) || "journey_completed".equals(e.code())) Cookies.clearAll(ctx);
            ctx.status(e.status()).json(Map.of("error", e.code()));
        });
    }

    private void landing(Context ctx) {
        String tagId = ctx.pathParam("tagId");
        Landing where = service.landing(tagId, ctx.cookie(Cookies.TOKEN));
        switch (where) {
            case RETURNING -> ctx.redirect("/status.html");
            case REGISTER -> ctx.redirect("/register.html?tag=" + URLEncoder.encode(tagId, StandardCharsets.UTF_8));
            case CLAIMED -> ctx.redirect("/notice.html?type=claimed");
            case UNKNOWN -> ctx.redirect("/notice.html?type=unknown");
        }
    }

    private void registerBag(Context ctx) {
        RegisterRequest req = ctx.bodyAsClass(RegisterRequest.class);
        Registration reg = service.register(req.tagId(), req.seatNo(), ctx.cookie(Cookies.TOKEN));
        Session session = service.authenticate(reg.token());
        writeCookies(ctx, reg.token(), session);
        ctx.status(201).json(service.status(session));
    }

    private void status(Context ctx) {
        String token = ctx.cookie(Cookies.TOKEN);
        Session session = service.authenticate(token);
        writeCookies(ctx, token, session);   // refreshes lifetime and cached status
        ctx.json(service.status(session));
    }

    private void command(Context ctx, boolean request) {
        String token = ctx.cookie(Cookies.TOKEN);
        Session session = service.authenticate(token);
        TagRequest req = ctx.bodyAsClass(TagRequest.class);
        if (request) service.requestCheckout(session, req.tagId());
        else service.cancelCheckout(session, req.tagId());

        Session fresh = service.authenticate(token);
        writeCookies(ctx, token, fresh);
        ctx.json(service.status(fresh));
    }

    private void writeCookies(Context ctx, String token, Session s) {
        long maxAge = service.cookieMaxAgeSeconds(s.journey());

        List<Map<String, Object>> bagInfo = new ArrayList<>();
        for (Bag b : s.bags()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tag", b.tagId());
            m.put("seat", b.seatNo());
            m.put("status", b.status().name());
            bagInfo.add(m);
        }
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("journey", s.journey().id());
        info.put("route", s.journey().route() == null ? "" : s.journey().route());
        info.put("bags", bagInfo);

        try {
            Cookies.set(ctx, Cookies.TOKEN, token, maxAge, true);
            Cookies.set(ctx, Cookies.INFO, Cookies.encode(mapper.writeValueAsString(info)), maxAge, false);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}