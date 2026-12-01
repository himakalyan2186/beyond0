package com.beyond0;

import com.beyond0.api.PassengerRoutes;
import com.beyond0.db.*;
import com.beyond0.dev.DevSeeder;
import com.beyond0.service.BagService;
import com.beyond0.service.PassengerService;
import io.javalin.Javalin;
import io.javalin.http.staticfiles.Location;

import java.util.Arrays;
import java.util.Map;

public class App {
    static final String BUS_ID = "BUS-1";

    public static void main(String[] args) {
        Database db = new Database("beyond0.db");
        JourneyRepository journeys = new JourneyRepository(db);
        BagRepository bags = new BagRepository(db);
        DeviceRepository devices = new DeviceRepository(db);
        EventRepository events = new EventRepository(db);

        BagService bagService = new BagService(bags, events);
        PassengerService passengers = new PassengerService(journeys, bags, devices, events, bagService, BUS_ID);

        if (Arrays.asList(args).contains("--seed")) {
            DevSeeder.seed(journeys, bags, BUS_ID, 10);
        }

        Javalin app = Javalin.create(config ->
                config.staticFiles.add("/public", Location.CLASSPATH));

        app.get("/api/ping", ctx -> ctx.json(Map.of("status", "ok", "service", "beyond0-hub")));
        new PassengerRoutes(passengers).mount(app);

        app.start("0.0.0.0", 8080);
    }
}