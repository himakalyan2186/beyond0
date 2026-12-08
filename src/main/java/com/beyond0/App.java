package com.beyond0;

import com.beyond0.api.InternalRoutes;
import com.beyond0.api.PassengerRoutes;
import com.beyond0.api.StaffRoutes;
import com.beyond0.db.*;
import com.beyond0.dev.DevSeeder;
import com.beyond0.service.*;
import io.javalin.Javalin;
import io.javalin.http.staticfiles.Location;

import java.util.Arrays;
import java.util.Map;

public class App {
    static final String BUS_ID = "BUS-1";

    public static void main(String[] args) {
        // Seconds without a reader sighting before a bag counts as missing (use e.g. 8 for demos)
        long absentSeconds = Long.getLong("absent.seconds", 15L);

        String pin = System.getenv("BEYOND0_STAFF_PIN");
        if (pin == null || pin.isBlank()) {
            pin = "1234";
            System.out.println("WARNING: using the default staff PIN 1234. Set BEYOND0_STAFF_PIN before real use.");
        }

        Database db = new Database("beyond0.db");
        JourneyRepository journeys = new JourneyRepository(db);
        BagRepository bags = new BagRepository(db);
        DeviceRepository devices = new DeviceRepository(db);
        EventRepository events = new EventRepository(db);
        ReloadRepository reloads = new ReloadRepository(db);

        BagService bagService = new BagService(bags, events);
        PassengerService passengers = new PassengerService(journeys, bags, devices, events, bagService, BUS_ID);
        StaffAuth staffAuth = new StaffAuth(pin);
        StaffService staff = new StaffService(journeys, bags, devices, reloads, events, bagService, BUS_ID);
        HardwareService hardware = new HardwareService(bags, bagService);
        MissingBagMonitor monitor = new MissingBagMonitor(
                journeys, bags, reloads, bagService, BUS_ID, absentSeconds * 1000);

        if (Arrays.asList(args).contains("--seed")) {
            DevSeeder.seed(bags, 10);
        }

        Javalin app = Javalin.create(config ->
                config.staticFiles.add("/public", Location.CLASSPATH));

        app.get("/api/ping", ctx -> ctx.json(Map.of("status", "ok", "service", "beyond0-hub")));
        new PassengerRoutes(passengers).mount(app);
        new StaffRoutes(staffAuth, staff).mount(app);
        new InternalRoutes(hardware).mount(app);

        monitor.start(2000);
        Runtime.getRuntime().addShutdownHook(new Thread(monitor::stop));

        app.start("0.0.0.0", 8080);
    }
}