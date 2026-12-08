package com.beyond0.db;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DeviceRepository {
    private final Database db;

    public DeviceRepository(Database db) { this.db = db; }

    public void insert(String tokenHash, String tagId, long journeyId, long now, String uaHash) {
        String sql = "INSERT INTO devices (token_hash, tag_id, journey_id, created_at, ua_hash) VALUES (?,?,?,?,?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tokenHash);
            ps.setString(2, tagId);
            ps.setLong(3, journeyId);
            ps.setLong(4, now);
            ps.setString(5, uaHash);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("insert device failed", e);
        }
    }

    /** Returns the tag this device token is authorized for, if any. */
    public Optional<String> findTagByTokenHash(String tokenHash) {
        String sql = "SELECT tag_id FROM devices WHERE token_hash = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tokenHash);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DbException("find device failed", e);
        }
    }

    /** Invalidates all tokens of a journey (used when the journey completes). */
    public void deleteByJourney(long journeyId) {
        String sql = "DELETE FROM devices WHERE journey_id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, journeyId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("delete devices failed", e);
        }
    }
        public record DeviceInfo(String tagId, long journeyId) {}

    /** All bags this device token is linked to. */
    public List<DeviceInfo> findByTokenHash(String tokenHash) {
        String sql = "SELECT tag_id, journey_id FROM devices WHERE token_hash = ?";
        List<DeviceInfo> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tokenHash);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new DeviceInfo(rs.getString(1), rs.getLong(2)));
            }
            return out;
        } catch (SQLException e) {
            throw new DbException("find devices failed", e);
        }
    }
        /** Removes every phone link for one bag (used when staff release it). */
    public void deleteByTag(String tagId) {
        String sql = "DELETE FROM devices WHERE tag_id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tagId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("delete devices by tag failed", e);
        }
    }
}