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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.examfinder.model.Cert;
import com.examfinder.model.ExamSchedule;
import com.examfinder.model.FetchState;

/** exam_fetch(받은 기록)와 exam_schedule(받은 행). 일정은 방문자와 관계없이 모두가 함께 쓴다. */
public class ScheduleDao {

    private static final String FETCH_COLUMNS = "jm_cd, impl_year, succeeded_at, row_count, last_attempt_at, last_error";
    private static final String SCHEDULE_COLUMNS = """
            impl_year, impl_seq, description,
            doc_reg_start, doc_reg_end, doc_exam_start, doc_exam_end, doc_pass,
            prac_reg_start, prac_reg_end, prac_exam_start, prac_exam_end, prac_pass""";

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
        String sql = "SELECT " + SCHEDULE_COLUMNS + " FROM exam_schedule WHERE jm_cd = ? ORDER BY impl_year, row_no";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            try (ResultSet rs = ps.executeQuery()) {
                List<ExamSchedule> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(readSchedule(rs));
                }
                return rows;
            }
        }
    }

    /**
     * fromYear부터 toYear까지 모든 자격증의 받은 기록 (시험 찾기가 613종목을 한꺼번에 견줄 때).
     * 자격증마다 읽으면 쿼리가 1,200번이 넘어서 한 번에 읽는다.
     */
    public List<FetchState> fetchesBetween(int fromYear, int toYear) throws SQLException {
        String sql = "SELECT " + FETCH_COLUMNS + " FROM exam_fetch WHERE impl_year BETWEEN ? AND ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, fromYear);
            ps.setInt(2, toYear);
            try (ResultSet rs = ps.executeQuery()) {
                List<FetchState> list = new ArrayList<>();
                while (rs.next()) {
                    list.add(readFetch(rs));
                }
                return list;
            }
        }
    }

    /** fromYear부터 toYear까지 모든 자격증의 저장된 일정 행을 종목코드별로 (연도, 받은 순서). */
    public Map<String, List<ExamSchedule>> schedulesBetween(int fromYear, int toYear) throws SQLException {
        String sql = "SELECT jm_cd, " + SCHEDULE_COLUMNS
                + " FROM exam_schedule WHERE impl_year BETWEEN ? AND ? ORDER BY jm_cd, impl_year, row_no";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, fromYear);
            ps.setInt(2, toYear);
            try (ResultSet rs = ps.executeQuery()) {
                Map<String, List<ExamSchedule>> byCert = new LinkedHashMap<>();
                while (rs.next()) {
                    // computeIfAbsent의 람다는 키를 쓰지 않아 Eclipse가 경고를 내므로 get과 put으로 쓴다 (HomeView와 같다)
                    String jmCd = rs.getString("jm_cd");
                    List<ExamSchedule> rows = byCert.get(jmCd);
                    if (rows == null) {
                        rows = new ArrayList<>();
                        byCert.put(jmCd, rows);
                    }
                    rows.add(readSchedule(rs));
                }
                return byCert;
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

    /** 나눠 받기가 받을 자격증 하나의 한 해. */
    public record FillTarget(Cert cert, int year) {
    }

    /**
     * 나눠 받을 차례인 자격증·연도 (PLAN.md 12장 결정 8).
     * 한 번도 시도하지 않은 것, 받은 적이 없는 것(실패만 함), 받은 지 오래된 것 순서로 고른다.
     *
     * @param staleBefore 이보다 뒤에 받은 것은 아직 새것이라 고르지 않는다
     * @param retryBefore 이보다 뒤에 시도한 것(성공이든 실패든)은 고르지 않는다. 실패한 것을 되풀이하지 않게
     */
    public List<FillTarget> fillTargets(List<Integer> years, LocalDateTime staleBefore, LocalDateTime retryBefore,
            int limit) throws SQLException {
        String sql = """
                SELECT c.jm_cd, c.name, c.qualgb_cd, c.grade, c.field_group, c.field, y.impl_year
                  FROM cert c
                 CROSS JOIN (%s) y
                  LEFT JOIN exam_fetch f ON f.jm_cd = c.jm_cd AND f.impl_year = y.impl_year
                 WHERE f.jm_cd IS NULL
                    OR ((f.succeeded_at IS NULL OR f.succeeded_at < ?) AND f.last_attempt_at < ?)
                 ORDER BY f.jm_cd IS NOT NULL, f.succeeded_at IS NOT NULL, f.succeeded_at, f.last_attempt_at,
                          y.impl_year, c.jm_cd
                 LIMIT ?
                """.formatted(yearsTable(years));
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            int i = setYears(ps, years);
            ps.setTimestamp(i++, Timestamp.valueOf(staleBefore));
            ps.setTimestamp(i++, Timestamp.valueOf(retryBefore));
            ps.setInt(i, limit);
            try (ResultSet rs = ps.executeQuery()) {
                List<FillTarget> targets = new ArrayList<>();
                while (rs.next()) {
                    targets.add(new FillTarget(CertDao.read(rs), rs.getInt("impl_year")));
                }
                return targets;
            }
        }
    }

    /**
     * since 뒤에 외부 API를 부른 자격증·연도 수 (성공과 실패 모두, 누가 불렀든).
     * 같은 것을 그사이 여러 번 불렀어도 마지막 시각만 남아서 한 번으로 센다. 실제 호출 수보다 적을 수 있다.
     */
    public int countAttemptedSince(LocalDateTime since) throws SQLException {
        String sql = "SELECT COUNT(*) FROM exam_fetch WHERE last_attempt_at >= ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(since));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** 아직 한 번도 받지 못한 자격증·연도 수 (모든 종목 × years). */
    public int countNeverReceived(List<Integer> years) throws SQLException {
        String sql = """
                SELECT COUNT(*)
                  FROM cert c
                 CROSS JOIN (%s) y
                  LEFT JOIN exam_fetch f ON f.jm_cd = c.jm_cd AND f.impl_year = y.impl_year
                 WHERE f.succeeded_at IS NULL
                """.formatted(yearsTable(years));
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            setYears(ps, years);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** 연도 목록을 한 열짜리 표로: SELECT ? AS impl_year UNION ALL SELECT ? … (값은 setYears로 넣는다). */
    private static String yearsTable(List<Integer> years) {
        if (years.isEmpty()) {
            throw new IllegalArgumentException("연도가 하나는 있어야 합니다");
        }
        return "SELECT ? AS impl_year" + " UNION ALL SELECT ?".repeat(years.size() - 1);
    }

    /** @return 다음 매개변수의 번호 */
    private static int setYears(PreparedStatement ps, List<Integer> years) throws SQLException {
        int i = 1;
        for (int year : years) {
            ps.setInt(i++, year);
        }
        return i;
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

    private static ExamSchedule readSchedule(ResultSet rs) throws SQLException {
        return new ExamSchedule(rs.getInt("impl_year"), rs.getInt("impl_seq"), rs.getString("description"),
                date(rs, "doc_reg_start"), date(rs, "doc_reg_end"), date(rs, "doc_exam_start"),
                date(rs, "doc_exam_end"), date(rs, "doc_pass"),
                date(rs, "prac_reg_start"), date(rs, "prac_reg_end"), date(rs, "prac_exam_start"),
                date(rs, "prac_exam_end"), date(rs, "prac_pass"));
    }

    private static FetchState readFetch(ResultSet rs) throws SQLException {
        Timestamp succeeded = rs.getTimestamp("succeeded_at");
        return new FetchState(rs.getString("jm_cd"), rs.getInt("impl_year"),
                succeeded == null ? null : succeeded.toLocalDateTime(), rs.getInt("row_count"),
                rs.getTimestamp("last_attempt_at").toLocalDateTime(), rs.getString("last_error"));
    }
}
