package com.examfinder.service;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.examfinder.config.KoreaTime;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.model.Cert;
import com.examfinder.model.ExamSchedule;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;

/**
 * 저장된 일정 읽기 (PLAN.md 6.3 R6 자격증 일정표). 외부 API를 부르지 않으므로 인증키가 없어도 동작한다.
 * 새로 받는 일은 ScheduleService가 한다.
 */
public class StoredSchedules {

    /**
     * 한 해의 저장된 일정.
     *
     * @param fetch 받기 기록. 한 번도 시도하지 않았으면 null
     * @param needsRefresh 화면을 열었을 때 새로 받아야 하는가 (한 번도 받지 않았거나 24시간이 지남, FetchPolicy)
     */
    public record Year(int year, FetchState fetch, List<ExamStage> stages, boolean needsRefresh) {
    }

    /** 자격증 하나의 올해와 내년 일정 (첫 화면에서 담은 자격증마다 읽는다). */
    public record CertSchedule(Cert cert, List<Year> years) {
    }

    private final ScheduleDao dao;

    public StoredSchedules(ScheduleDao dao) {
        this.dao = dao;
    }

    /** 올해와 내년. 행을 시험 단계로 묶어 돌려준다. */
    public List<Year> read(Cert cert) throws SQLException {
        Map<Integer, FetchState> fetches = new HashMap<>();
        for (FetchState f : dao.fetches(cert.jmCd())) {
            fetches.put(f.implYear(), f);
        }
        List<ExamSchedule> rows = dao.schedules(cert.jmCd());
        LocalDateTime now = KoreaTime.now();
        List<Year> years = new ArrayList<>();
        for (int year : ScheduleService.yearsToShow()) {
            List<ExamSchedule> yearRows = rows.stream().filter(r -> r.implYear() == year).toList();
            FetchState fetch = fetches.get(year);
            boolean needsRefresh = FetchPolicy.decide(fetch, now, FetchPolicy.Mode.NORMAL) == FetchPolicy.Decision.FETCH;
            years.add(new Year(year, fetch, ExamStages.from(yearRows, cert.qualgbCd()), needsRefresh));
        }
        return years;
    }
}
