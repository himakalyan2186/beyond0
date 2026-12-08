package com.beyond0.db;

import java.sql.*;
import java.util.Optional;

public class ReloadRepository {
    private final Database db;

    public ReloadRepository(Database db) { this.db = db; }

    public void start(long journeyId, long now, long expiresAt, String startedBy) {
        String sql = "INSERT INTO reload_windows (journey_id, started_at, expires_at, started_by) VALUES (?,?,?,?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, journeyId);
            ps.setLong(2, now);
            ps.setLong(3, expiresAt);
            ps.setString(4, startedBy);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("start reload failed", e);
        }
    }

    /** When the open reload window ends, or empty if reload mode is off. */
    public Optional<Long> activeUntil(long journeyId, long now) {
        String sql = """
            SELECT MAX(expires_at) FROM reload_windows
             WHERE journey_id = ? AND started_at <= ? AND expires_at > ?""";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, journeyId);
            ps.setLong(2, now);
            ps.setLong(3, now);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                long v = rs.getLong(1);
                return rs.wasNull() ? Optional.empty() : Optional.of(v);
            }
        } catch (SQLException e) {
            throw new DbException("reload query failed", e);
        }
    }

    public void stopAll(long journeyId, long now) {
        String sql = "UPDATE reload_windows SET expires_at = ? WHERE journey_id = ? AND expires_at > ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, now);
            ps.setLong(2, journeyId);
            ps.setLong(3, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("stop reload failed", e);
        }
    }
}