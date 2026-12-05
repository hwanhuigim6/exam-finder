package com.examfinder.service;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.examfinder.config.KoreaTime;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.PeriodDao;
import com.examfinder.model.Cert;
import com.examfinder.model.FreePeriod;

/**
 * 내 시험 찾기 (PLAN.md 6.3 R1). 첫 화면(HomeServlet)과 GET /api/matches가 함께 써서 두 결과가 늘 같다 (PLAN.md 3.3).
 * DB에 저장된 일정만 읽고 외부 API는 부르지 않는다.
 */
public class MatchService {

    /**
     * @param spans 비는 기간을 합친 것 (지난 기간은 뺌). 겹치는 시험이 없을 때 "확인한 기간"으로 보여 준다
     * @param schedules 담은 자격증마다 올해와 내년의 저장된 일정. 받지 못한 해를 "시험 없음"처럼 보이지 않게 따로 알린다
     */
    public record Result(LocalDate today, List<Cert> goals, List<FreePeriod> periods, List<ExamMatcher.FreeSpan> spans,
            List<StoredSchedules.CertSchedule> schedules, List<ExamMatcher.Match> matches) {
    }

    private final GoalDao goalDao;
    private final PeriodDao periodDao;
    private final StoredSchedules stored;

    public MatchService(GoalDao goalDao, PeriodDao periodDao, StoredSchedules stored) {
        this.goalDao = goalDao;
        this.periodDao = periodDao;
        this.stored = stored;
    }

    /** 자격증마다 일정을 따로 읽는다. 담을 수 있는 자격증이 20개까지라 쿼리는 많아야 40번이다. */
    public Result find(String ownerId) throws SQLException {
        LocalDate today = KoreaTime.today();
        List<Cert> goals = goalDao.listByOwner(ownerId);
        List<FreePeriod> periods = periodDao.listByOwner(ownerId);
        List<StoredSchedules.CertSchedule> schedules = new ArrayList<>();
        for (Cert cert : goals) {
            schedules.add(new StoredSchedules.CertSchedule(cert, stored.read(cert)));
        }
        return new Result(today, goals, periods, ExamMatcher.freeSpans(periods, today), schedules,
                ExamMatcher.match(schedules, periods, today));
    }
}
