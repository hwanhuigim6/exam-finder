package com.examfinder.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.examfinder.model.FreePeriod;

/** free_period 테이블. 모든 쿼리는 방문자 ID(owner_id)로 범위를 좁힌다. */
public class PeriodDao {

    /** 시작일이 빠른 순서. 같으면 짧은 기간, 먼저 넣은 기간 순서. */
    public List<FreePeriod> listByOwner(String ownerId) throws SQLException {
        String sql = """
                SELECT period_id, name, start_date, end_date
                  FROM free_period
                 WHERE owner_id = ?
                 ORDER BY start_date, end_date, period_id
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                List<FreePeriod> periods = new ArrayList<>();
                while (rs.next()) {
                    periods.add(new FreePeriod(
                            rs.getLong("period_id"),
                            rs.getString("name"),
                            rs.getDate("start_date").toLocalDate(),
                            rs.getDate("end_date").toLocalDate()));
                }
                return periods;
            }
        }
    }

    public int countByOwner(String ownerId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM free_period WHERE owner_id = ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /**
     * @throws java.sql.SQLIntegrityConstraintViolationException 같은 방문자에게 같은 날짜의 기간이 이미 있을 때 (MySQL 오류 1062)
     */
    public FreePeriod insert(String ownerId, String name, LocalDate startDate, LocalDate endDate,
            LocalDateTime createdAt) throws SQLException {
        String sql = """
                INSERT INTO free_period (owner_id, name, start_date, end_date, created_at)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (Connection con = Db.open();
                PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, ownerId);
            ps.setString(2, name);
            ps.setDate(3, Date.valueOf(startDate));
            ps.setDate(4, Date.valueOf(endDate));
            ps.setTimestamp(5, Timestamp.valueOf(createdAt));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return new FreePeriod(keys.getLong(1), name, startDate, endDate);
            }
        }
    }
}
