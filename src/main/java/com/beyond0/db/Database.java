package com.beyond0.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class Database {
    private final String url;

    public Database(String filePath) {
        this.url = "jdbc:sqlite:" + filePath;
        init();
    }

    /** Opens a new connection. Always use with try-with-resources. */
    public Connection connect() {
        try {
            Connection c = DriverManager.getConnection(url);
            try (Statement s = c.createStatement()) {
                s.execute("PRAGMA foreign_keys = ON");
                s.execute("PRAGMA busy_timeout = 5000");
            }
            return c;
        } catch (SQLException e) {
            throw new DbException("Cannot open database", e);
        }
    }

    private void init() {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            // WAL survives sudden power loss better, which matters on a bus
            s.execute("PRAGMA journal_mode = WAL");

            s.execute("""
                CREATE TABLE IF NOT EXISTS journeys (
                    id         INTEGER PRIMARY KEY AUTOINCREMENT,
                    bus_id     TEXT NOT NULL,
                    route      TEXT,
                    start_time INTEGER NOT NULL,
                    end_time   INTEGER,
                    status     TEXT NOT NULL DEFAULT 'ACTIVE'
                )""");

            s.execute("""
                CREATE TABLE IF NOT EXISTS bags (
                    tag_id        TEXT PRIMARY KEY,
                    journey_id    INTEGER REFERENCES journeys(id),
                    seat_no       TEXT,
                    status        TEXT NOT NULL DEFAULT 'UNREGISTERED',
                    tampered      INTEGER NOT NULL DEFAULT 0,
                    last_seen     INTEGER,
                    registered_at INTEGER
                )""");

                       s.execute("""
                CREATE TABLE IF NOT EXISTS devices (
                    token_hash TEXT NOT NULL,
                    tag_id     TEXT NOT NULL REFERENCES bags(tag_id),
                    journey_id INTEGER NOT NULL REFERENCES journeys(id),
                    created_at INTEGER NOT NULL,
                    ua_hash    TEXT,
                    PRIMARY KEY (token_hash, tag_id)
                )""");

            s.execute("""
                CREATE TABLE IF NOT EXISTS events (
                    id        INTEGER PRIMARY KEY AUTOINCREMENT,
                    tag_id    TEXT,
                    type      TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    details   TEXT
                )""");

            s.execute("""
                CREATE TABLE IF NOT EXISTS reload_windows (
                    id         INTEGER PRIMARY KEY AUTOINCREMENT,
                    journey_id INTEGER NOT NULL REFERENCES journeys(id),
                    started_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL,
                    started_by TEXT
                )""");

            s.execute("CREATE INDEX IF NOT EXISTS idx_bags_journey ON bags(journey_id)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_events_tag ON events(tag_id, timestamp)");
        } catch (SQLException e) {
            throw new DbException("Schema creation failed", e);
        }
    }
}