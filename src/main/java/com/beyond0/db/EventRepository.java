package com.beyond0.db;

import com.beyond0.domain.EventRecord;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class EventRepository {
    private final Database db;

    public EventRepository(Database db) { this.db = db; }

    public void log(String tagId, String type, String details, long now) {
        String sql = "INSERT INTO events (tag_id, type, timestamp, details) VALUES (?,?,?,?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tagId);
            ps.setString(2, type);
            ps.setLong(3, now);
            ps.setString(4, details);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("log event failed", e);
        }
    }

    public List<EventRecord> recent(int limit) {
        String sql = "SELECT * FROM events ORDER BY id DESC LIMIT ?";
        List<EventRecord> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new EventRecord(rs.getLong("id"), rs.getString("tag_id"),
                            rs.getString("type"), rs.getLong("timestamp"), rs.getString("details")));
                }
            }
            return out;
        } catch (SQLException e) {
            throw new DbException("recent events failed", e);
        }
    }
}