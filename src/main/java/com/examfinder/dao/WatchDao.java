package com.examfinder.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;

import com.examfinder.model.WatchState;

/** schedule_watch (하루 1번 새 일정 확인의 기록, PLAN.md 6.5). */
public class WatchDao {

    public Optional<WatchState> find(String qualgbCd, int year) throws SQLException {
        String sql = """
                SELECT qualgb_cd, impl_year, total_count, checked_at, last_attempt_at, last_error
                  FROM schedule_watch
                 WHERE qualgb_cd = ? AND impl_year = ?
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, qualgbCd);
            ps.setInt(2, year);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                int count = rs.getInt("total_count");
                Integer totalCount = rs.wasNull() ? null : count;
                Timestamp checked = rs.getTimestamp("checked_at");
                return Optional.of(new WatchState(rs.getString("qualgb_cd"), rs.getInt("impl_year"), totalCount,
                        checked == null ? null : checked.toLocalDateTime(),
                        rs.getTimestamp("last_attempt_at").toLocalDateTime(), rs.getString("last_error")));
            }
        }
    }

    public void saveSuccess(String qualgbCd, int year, int totalCount, LocalDateTime now) throws SQLException {
        String sql = """
                INSERT INTO schedule_watch (qualgb_cd, impl_year, total_count, checked_at, last_attempt_at, last_error)
                VALUES (?, ?, ?, ?, ?, NULL) AS new
                ON DUPLICATE KEY UPDATE total_count = new.total_count, checked_at = new.checked_at,
                                        last_attempt_at = new.last_attempt_at, last_error = NULL
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, qualgbCd);
            ps.setInt(2, year);
            ps.setInt(3, totalCount);
            ps.setTimestamp(4, Timestamp.valueOf(now));
            ps.setTimestamp(5, Timestamp.valueOf(now));
            ps.executeUpdate();
        }
    }

    /** 실패를 남긴다. 지난번에 확인한 건수와 시각은 그대로 둔다. */
    public void saveFailure(String qualgbCd, int year, String errorKind, LocalDateTime now) throws SQLException {
        String sql = """
                INSERT INTO schedule_watch (qualgb_cd, impl_year, total_count, checked_at, last_attempt_at, last_error)
                VALUES (?, ?, NULL, NULL, ?, ?) AS new
                ON DUPLICATE KEY UPDATE last_attempt_at = new.last_attempt_at, last_error = new.last_error
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, qualgbCd);
            ps.setInt(2, year);
            ps.setTimestamp(3, Timestamp.valueOf(now));
            ps.setString(4, errorKind);
            ps.executeUpdate();
        }
    }
}
