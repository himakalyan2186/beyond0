package com.beyond0.db;

import com.beyond0.domain.Bag;
import com.beyond0.domain.BagStatus;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BagRepository {
    private final Database db;

    public BagRepository(Database db) { this.db = db; }

    /** Adds a new physical tag to inventory (status UNREGISTERED). Returns false if it already exists. */
    public boolean addTag(String tagId) {
        String sql = "INSERT OR IGNORE INTO bags (tag_id) VALUES (?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tagId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DbException("addTag failed", e);
        }
    }

    public Optional<Bag> find(String tagId) {
        String sql = "SELECT * FROM bags WHERE tag_id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tagId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DbException("find bag failed", e);
        }
    }

    /**
     * Atomically claims an unregistered tag for a journey.
     * Returns true only for the single caller that wins the claim.
     */
    public boolean register(String tagId, long journeyId, String seatNo, long now) {
        String sql = """
            UPDATE bags
               SET journey_id = ?, seat_no = ?, status = 'ACTIVE',
                   registered_at = ?, last_seen = ?
             WHERE tag_id = ? AND status = 'UNREGISTERED'""";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, journeyId);
            ps.setString(2, seatNo);
            ps.setLong(3, now);
            ps.setLong(4, now);
            ps.setString(5, tagId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DbException("register bag failed", e);
        }
    }

    public void updateStatus(String tagId, BagStatus status) {
        String sql = "UPDATE bags SET status = ? WHERE tag_id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, tagId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("update status failed", e);
        }
    }
        /** Changes status only if it is still `expected`. Returns true if the change was applied. */
    public boolean compareAndSetStatus(String tagId, BagStatus expected, BagStatus next) {
        String sql = "UPDATE bags SET status = ? WHERE tag_id = ? AND status = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, next.name());
            ps.setString(2, tagId);
            ps.setString(3, expected.name());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DbException("compareAndSetStatus failed", e);
        }
    }

    public void touchSeen(String tagId, long now) {
        String sql = "UPDATE bags SET last_seen = ? WHERE tag_id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, now);
            ps.setString(2, tagId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("touchSeen failed", e);
        }
    }

    public void setTampered(String tagId, boolean tampered) {
        String sql = "UPDATE bags SET tampered = ? WHERE tag_id = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, tampered ? 1 : 0);
            ps.setString(2, tagId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("setTampered failed", e);
        }
    }

    public List<Bag> listByJourney(long journeyId) {
        String sql = "SELECT * FROM bags WHERE journey_id = ? ORDER BY seat_no";
        List<Bag> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, journeyId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
            return out;
        } catch (SQLException e) {
            throw new DbException("listByJourney failed", e);
        }
    }

    /** Frees every tag of a finished journey so the physical bags can be reused. */
    public void releaseJourney(long journeyId) {
        String sql = """
            UPDATE bags
               SET journey_id = NULL, seat_no = NULL, status = 'UNREGISTERED',
                   tampered = 0, last_seen = NULL, registered_at = NULL
             WHERE journey_id = ?""";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, journeyId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("releaseJourney failed", e);
        }
    }

    private Bag map(ResultSet rs) throws SQLException {
        long jid = rs.getLong("journey_id");
        Long journeyId = rs.wasNull() ? null : jid;
        long seen = rs.getLong("last_seen");
        Long lastSeen = rs.wasNull() ? null : seen;
        long reg = rs.getLong("registered_at");
        Long registeredAt = rs.wasNull() ? null : reg;
        return new Bag(
                rs.getString("tag_id"), journeyId, rs.getString("seat_no"),
                BagStatus.valueOf(rs.getString("status")),
                rs.getInt("tampered") == 1, lastSeen, registeredAt);
    }
        public List<Bag> listAll() {
        String sql = "SELECT * FROM bags ORDER BY tag_id";
        List<Bag> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(map(rs));
            return out;
        } catch (SQLException e) {
            throw new DbException("listAll failed", e);
        }
    }

    /** Frees one tag (lost phone, wrong seat): it can be claimed again. */
    public void release(String tagId) {
        String sql = """
            UPDATE bags
               SET journey_id = NULL, seat_no = NULL, status = 'UNREGISTERED',
                   tampered = 0, last_seen = NULL, registered_at = NULL
             WHERE tag_id = ?""";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tagId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException("release bag failed", e);
        }
    }
}