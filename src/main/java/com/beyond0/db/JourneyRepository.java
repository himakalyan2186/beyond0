package com.beyond0.db;

import com.beyond0.domain.Journey;

import java.sql.*;
import java.util.Optional;

public class JourneyRepository {
    private final Database db;

    public JourneyRepository(Database db) { this.db = db; }

    public long create(String busId, String route, long startTime, Long endTime) {
        String sql = "INSERT INTO journeys (bus_id, route, start_time, end_time) VALUES (?,?,?,?)";
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, busId);
            ps.setString(2, route);
            ps.setLong(3, startTime);
            if (endTime == null) ps.setNull(4, Types.INTEGER); else ps.setLong(4, endTime);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        } catch (SQLException e) {
            throw new DbException("create journey failed", e);
        }
    }

    public Optional<Journey> find(long id) {
        return queryOne("SELECT * FROM journeys WHERE id = ?", ps -> ps.setLong(1, id));
    }

    /** The currently running journey for a bus, if any. */
    public Optional<Journey> findActiveForBus(String busId) {
        return queryOne(
            "SELECT * FROM journeys WHERE bus_id = ? AND status = 'ACTIVE' ORDER BY start_time DESC LIMIT 1",
            ps -> ps.setString(1, busId));
    }

    public void markCompleted(long id, long now) {
        String sql = "UPDATE journeys SET status = 'COMPLETED', end_time = ? WHERE id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, now);
            ps.setLong(2, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("complete journey failed", e);
        }
    }

    private interface Binder { void bind(PreparedStatement ps) throws SQLException; }

    private Optional<Journey> queryOne(String sql, Binder binder) {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                long end = rs.getLong("end_time");
                Long endTime = rs.wasNull() ? null : end;
                return Optional.of(new Journey(
                        rs.getLong("id"), rs.getString("bus_id"), rs.getString("route"),
                        rs.getLong("start_time"), endTime, rs.getString("status")));
            }
        } catch (SQLException e) {
            throw new DbException("journey query failed", e);
        }
    }
}