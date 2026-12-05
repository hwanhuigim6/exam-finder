package com.examfinder.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.examfinder.model.ExamSchedule;
import com.examfinder.model.FetchState;

/** exam_fetch(받은 기록)와 exam_schedule(받은 행). 일정은 방문자와 관계없이 모두가 함께 쓴다. */
public class ScheduleDao {

    private static final String FETCH_COLUMNS = "jm_cd, impl_year, succeeded_at, row_count, last_attempt_at, last_error";

    public Optional<FetchState> findFetch(String jmCd, int year) throws SQLException {
        String sql = "SELECT " + FETCH_COLUMNS + " FROM exam_fetch WHERE jm_cd = ? AND impl_year = ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            ps.setInt(2, year);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readFetch(rs)) : Optional.empty();
            }
        }
    }

    /** 한 자격증의 연도별 받은 기록 (연도 순서). */
    public List<FetchState> fetches(String jmCd) throws SQLException {
        String sql = "SELECT " + FETCH_COLUMNS + " FROM exam_fetch WHERE jm_cd = ? ORDER BY impl_year";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            try (ResultSet rs = ps.executeQuery()) {
                List<FetchState> list = new ArrayList<>();
                while (rs.next()) {
                    list.add(readFetch(rs));
                }
                return list;
            }
        }
    }

    /** 한 자격증의 저장된 일정 행 (연도, 받은 순서). */
    public List<ExamSchedule> schedules(String jmCd) throws SQLException {
        String sql = """
                SELECT impl_year, impl_seq, description,
                       doc_reg_start, doc_reg_end, doc_exam_start, doc_exam_end, doc_pass,
                       prac_reg_start, prac_reg_end, prac_exam_start, prac_exam_end, prac_pass
                  FROM exam_schedule
                 WHERE jm_cd = ?
                 ORDER BY impl_year, row_no
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            try (ResultSet rs = ps.executeQuery()) {
                List<ExamSchedule> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(new ExamSchedule(rs.getInt("impl_year"), rs.getInt("impl_seq"),
                            rs.getString("description"),
                            date(rs, "doc_reg_start"), date(rs, "doc_reg_end"), date(rs, "doc_exam_start"),
                            date(rs, "doc_exam_end"), date(rs, "doc_pass"),
                            date(rs, "prac_reg_start"), date(rs, "prac_reg_end"), date(rs, "prac_exam_start"),
                            date(rs, "prac_exam_end"), date(rs, "prac_pass")));
                }
                return rows;
            }
        }
    }

    /**
     * 새로 받은 한 해 일정으로 바꾼다. 받은 기록 갱신, 예전 행 삭제, 새 행 저장을 한 트랜잭션으로 한다.
     * 도중에 실패하면 모두 취소되어 예전 일정이 그대로 남는다.
     * 받은 기록을 먼저 고치는 이유: 그 행이 잠겨서, 같은 자격증을 동시에 받는 다른 요청이 끝날 때까지 기다리게 된다.
     */
    public void saveSuccess(String jmCd, int year, List<ExamSchedule> rows, LocalDateTime now) throws SQLException {
        String upsert = """
                INSERT INTO exam_fetch (jm_cd, impl_year, succeeded_at, row_count, last_attempt_at, last_error)
                VALUES (?, ?, ?, ?, ?, NULL) AS new
                ON DUPLICATE KEY UPDATE succeeded_at = new.succeeded_at, row_count = new.row_count,
                                        last_attempt_at = new.last_attempt_at, last_error = NULL
                """;
        String delete = "DELETE FROM exam_schedule WHERE jm_cd = ? AND impl_year = ?";
        String insert = """
                INSERT INTO exam_schedule (jm_cd, impl_year, row_no, impl_seq, description,
                    doc_reg_start, doc_reg_end, doc_exam_start, doc_exam_end, doc_pass,
                    prac_reg_start, prac_reg_end, prac_exam_start, prac_exam_end, prac_pass)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection con = Db.open()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement ps = con.prepareStatement(upsert)) {
                    ps.setString(1, jmCd);
                    ps.setInt(2, year);
                    ps.setTimestamp(3, Timestamp.valueOf(now));
                    ps.setInt(4, rows.size());
                    ps.setTimestamp(5, Timestamp.valueOf(now));
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = con.prepareStatement(delete)) {
                    ps.setString(1, jmCd);
                    ps.setInt(2, year);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = con.prepareStatement(insert)) {
                    int rowNo = 1;
                    for (ExamSchedule r : rows) {
                        int i = 1;
                        ps.setString(i++, jmCd);
                        ps.setInt(i++, year);
                        ps.setInt(i++, rowNo++);
                        ps.setInt(i++, r.implSeq());
                        ps.setString(i++, r.description());
                        // 빈 날짜(null)가 섞여 있어 null을 받는 Arrays.asList를 쓴다
                        for (LocalDate d : Arrays.asList(r.docRegStart(), r.docRegEnd(), r.docExamStart(),
                                r.docExamEnd(), r.docPass(), r.pracRegStart(), r.pracRegEnd(), r.pracExamStart(),
                                r.pracExamEnd(), r.pracPass())) {
                            ps.setDate(i++, d == null ? null : Date.valueOf(d));
                        }
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                con.commit();
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    /** 받기에 실패했다고 남긴다. 예전에 받은 일정과 성공 시각은 그대로 둔다. */
    public void saveFailure(String jmCd, int year, String errorKind, LocalDateTime now) throws SQLException {
        String sql = """
                INSERT INTO exam_fetch (jm_cd, impl_year, succeeded_at, row_count, last_attempt_at, last_error)
                VALUES (?, ?, NULL, 0, ?, ?) AS new
                ON DUPLICATE KEY UPDATE last_attempt_at = new.last_attempt_at, last_error = new.last_error
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            ps.setInt(2, year);
            ps.setTimestamp(3, Timestamp.valueOf(now));
            ps.setString(4, errorKind);
            ps.executeUpdate();
        }
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

    private static FetchState readFetch(ResultSet rs) throws SQLException {
        Timestamp succeeded = rs.getTimestamp("succeeded_at");
        return new FetchState(rs.getString("jm_cd"), rs.getInt("impl_year"),
                succeeded == null ? null : succeeded.toLocalDateTime(), rs.getInt("row_count"),
                rs.getTimestamp("last_attempt_at").toLocalDateTime(), rs.getString("last_error"));
    }
}
