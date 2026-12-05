package com.examfinder.service;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import com.examfinder.config.KoreaTime;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.external.ExternalApiException;
import com.examfinder.external.ExternalApiException.Kind;
import com.examfinder.external.QualExamClient;
import com.examfinder.model.Cert;
import com.examfinder.model.ExamSchedule;
import com.examfinder.model.FetchState;

/**
 * 시험일정 받기 (PLAN.md 6.3 R4). 올해와 내년 일정을 외부 API에서 받아 DB에 저장한다.
 * 화면은 DB만 읽으므로, 외부 API가 멈춰도 받아 둔 일정은 보인다.
 */
public class ScheduleService {

    private static final Logger LOG = Logger.getLogger(ScheduleService.class.getName());

    /** 한 해의 결과. */
    public enum Status {
        /** 지금 새로 받았다 */
        UPDATED,
        /** 24시간 안에 받은 것을 그대로 쓴다 */
        FRESH,
        /** 정상이지만 그해 일정이 아직 0건이다 (공고 전) */
        NOT_ANNOUNCED,
        /** 받지 못했다. 예전에 받은 일정이 있으면 그것이 남아 있다 */
        FAILED
    }

    /**
     * @param fetchedAt 지금 보여 주는 일정을 받은 때. 한 번도 받지 못했으면 null
     * @param error FAILED일 때 실패 종류, 아니면 null
     */
    public record YearResult(int year, Status status, int rows, LocalDateTime fetchedAt, Kind error) {
    }

    public record RefreshResult(String jmCd, List<YearResult> years) {
        public boolean anyFailed() {
            return years.stream().anyMatch(y -> y.status() == Status.FAILED);
        }
    }

    /** exam_schedule.description 열의 길이. 이보다 길면 응답이 이상한 것으로 본다. */
    private static final int DESCRIPTION_MAX = 100;

    private final ScheduleDao dao;
    private final QualExamClient client;

    public ScheduleService(ScheduleDao dao, QualExamClient client) {
        this.dao = dao;
        this.client = client;
    }

    /** 올해와 내년 (한국 시간 기준). 12월에는 다음 해 일정이 공고되기 시작한다. */
    public static List<Integer> yearsToShow() {
        int thisYear = KoreaTime.today().getYear();
        return List.of(thisYear, thisYear + 1);
    }

    /**
     * 올해와 내년 일정을 필요하면 받는다.
     *
     * @throws com.examfinder.config.MissingConfigException 받아야 하는데 인증키가 설정되지 않았을 때
     */
    public RefreshResult refresh(Cert cert, FetchPolicy.Mode mode) throws SQLException {
        List<YearResult> years = new ArrayList<>();
        for (int year : yearsToShow()) {
            years.add(refreshYear(cert, year, mode));
        }
        return new RefreshResult(cert.jmCd(), years);
    }

    public YearResult refreshYear(Cert cert, int year, FetchPolicy.Mode mode) throws SQLException {
        FetchState state = dao.findFetch(cert.jmCd(), year).orElse(null);
        LocalDateTime now = KoreaTime.now();
        return switch (FetchPolicy.decide(state, now, mode)) {
            case FRESH -> new YearResult(year, state.rowCount() == 0 ? Status.NOT_ANNOUNCED : Status.FRESH,
                    state.rowCount(), state.succeededAt(), null);
            case WAIT_AFTER_FAILURE -> failed(year, state, Kind.fromStored(state.lastError()));
            case FETCH -> fetchAndSave(cert, year, state, now);
        };
    }

    private YearResult fetchAndSave(Cert cert, int year, FetchState before, LocalDateTime now) throws SQLException {
        List<ExamSchedule> rows;
        try {
            rows = client.fetchYear(year, cert.qualgbCd(), cert.jmCd());
            checkRows(rows, year);
        } catch (ExternalApiException e) {
            LOG.warning("일정 받기 실패 " + cert.jmCd() + " " + year + " " + e.kind() + ": " + e.getMessage());
            dao.saveFailure(cert.jmCd(), year, e.kind().name(), now);
            return failed(year, before, e.kind());
        }
        dao.saveSuccess(cert.jmCd(), year, rows, now);
        return new YearResult(year, rows.isEmpty() ? Status.NOT_ANNOUNCED : Status.UPDATED, rows.size(), now, null);
    }

    /** 요청한 연도가 아닌 행이나 너무 긴 설명은 저장하지 않는다. 일부만 저장하면 일정이 빠진 채 보이기 때문이다. */
    static void checkRows(List<ExamSchedule> rows, int year) throws ExternalApiException {
        for (ExamSchedule r : rows) {
            if (r.implYear() != year) {
                throw new ExternalApiException(Kind.BAD_RESPONSE, year + "년을 물었는데 " + r.implYear() + "년 행이 옴");
            }
            if (r.description().length() > DESCRIPTION_MAX) {
                throw new ExternalApiException(Kind.BAD_RESPONSE, "description이 " + DESCRIPTION_MAX + "자보다 김");
            }
        }
    }

    private static YearResult failed(int year, FetchState before, Kind kind) {
        boolean hasOld = before != null && before.everSucceeded();
        return new YearResult(year, Status.FAILED, hasOld ? before.rowCount() : 0,
                hasOld ? before.succeededAt() : null, kind);
    }
}
