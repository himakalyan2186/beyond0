package com.beyond0.api;

import com.beyond0.service.HardwareService;
import com.beyond0.service.PortalException;
import io.javalin.Javalin;

import java.util.List;
import java.util.Map;

public class InternalRoutes {
    public record ScanRequest(List<String> tags) {}
    public record TamperRequest(String tagId) {}

    private final HardwareService hardware;

    public InternalRoutes(HardwareService hardware) {
        this.hardware = hardware;
    }

    public void mount(Javalin app) {
        // Only the hub itself (the reader process or the simulator opened on the hub) may call these.
        app.before("/internal/*", ctx -> {
            if (!isLoopback(ctx.ip())) throw new PortalException(403, "internal_only");
        });

        app.post("/internal/rfid-scan", ctx ->
                ctx.json(hardware.onReaderScan(ctx.bodyAsClass(ScanRequest.class).tags())));

        app.post("/internal/tamper", ctx -> {
            hardware.onTamper(ctx.bodyAsClass(TamperRequest.class).tagId());
            ctx.json(Map.of("ok", true));
        });

        app.get("/internal/bags", ctx -> ctx.json(hardware.allBags()));
    }

    private static boolean isLoopback(String ip) {
        return "127.0.0.1".equals(ip) || "0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip);
    }
}