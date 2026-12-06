package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.ExamMatcher;
import com.examfinder.service.MatchService;
import com.examfinder.service.RegistrationStatus;
import com.examfinder.service.RegistrationStatus.Kind;
import com.examfinder.service.StoredSchedules;
import com.examfinder.web.HomeView.ScheduleNotice;

/** 첫 화면 전체 (PLAN.md 4장 "상태별로 보여 줄 것"). 받지 못한 일정이 "겹치는 시험 없음"에 묻히지 않는지 본다. */
class HomeViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    private static final LocalDateTime CHECKED = LocalDateTime.of(2026, 12, 6, 2, 10);
    private static final Cert COOK = new Cert("7910", "한식조리기능사", "T", "기능사", "음식서비스", "조리");
    private static final Cert INFO = new Cert("1320", "정보처리기사", "T", "기사", "정보통신", "정보기술");
    private static final ExamStage STAGE = new ExamStage(2026, 40, "필기", false,
            List.of(new DateRange(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 9))), false,
            new DateRange(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18)), LocalDate.of(2026, 12, 24));

    @Test
    void 접수가_끝난_결과는_따로_모은다() {
        HomeView view = HomeView.of(result(List.of(), List.of(match(Kind.UPCOMING), match(Kind.CLOSED), match(Kind.OPEN))), true);

        assertEquals(List.of("upcoming", "open"), view.matches().stream().map(MatchView::status).toList());
        assertEquals(List.of("closed"), view.closedMatches().stream().map(MatchView::status).toList());
        assertEquals("12월 6일 (일)", view.todayText());
    }

    @Test
    void 지난_기간은_세지_않고_따로_센다() {
        MatchService.Result r = new MatchService.Result(TODAY, List.of(COOK),
                List.of(new FreePeriod(1, "가을", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 5))),
                List.of(), List.of(), List.of());
        HomeView view = HomeView.of(r, true);

        assertEquals(0, view.periodCount());
        assertEquals(1, view.pastPeriodCount());
        assertTrue(view.onlyPastPeriods(), "지난 기간만 있으면 앞으로의 기간을 넣으라고 안내한다");
    }

    @Test
    void 공고_전인_해는_자격증을_묶어_한_알림으로() {
        List<String> refresh = new ArrayList<>();
        List<ScheduleNotice> notices = HomeView.notices(List.of(
                schedule(COOK, year(2026, ok(2026), List.of(STAGE)), year(2027, ok(2027), List.of())),
                schedule(INFO, year(2026, ok(2026), List.of(STAGE)), year(2027, ok(2027), List.of()))),
                true, TODAY, refresh);

        assertEquals(1, notices.size(), "받은 일정(2026년)은 알리지 않는다");
        ScheduleNotice n = notices.get(0);
        assertEquals("not-announced", n.state());
        assertEquals(2027, n.year());
        assertEquals("일정이 아직 없습니다", n.text());
        assertEquals("한식조리기능사, 정보처리기사", n.certNames());
        assertEquals(HomeView.DAILY_CHECK_DETAIL, n.detail());
        assertNull(n.jmCd(), "여러 자격증을 묶은 알림은 일정표 하나로 이어 줄 수 없다");
        assertNull(n.retryCerts(), "공고 전은 받기에 실패한 것이 아니므로 [다시 시도]가 없다");
        assertEquals(List.of(), refresh);
    }

    @Test
    void 인증키가_없어_받지_못한_자격증도_해마다_한_알림으로() {
        List<String> refresh = new ArrayList<>();
        List<ScheduleNotice> notices = HomeView.notices(List.of(
                schedule(COOK, year(2026, null, List.of()), year(2027, null, List.of())),
                schedule(INFO, year(2026, null, List.of()), year(2027, null, List.of()))),
                false, TODAY, refresh);

        assertEquals(List.of(2026, 2027), notices.stream().map(ScheduleNotice::year).toList());
        for (ScheduleNotice n : notices) {
            assertEquals("failed", n.state());
            assertEquals("일정을 받지 못했습니다", n.text());
            assertEquals("한식조리기능사, 정보처리기사", n.certNames());
            assertTrue(n.detail().contains("인증키"));
            assertNull(n.retryCerts(), "인증키가 없으면 다시 시도해도 받을 수 없다");
        }
        assertEquals(List.of(), refresh, "인증키가 없으면 새로 받으려 하지 않는다");
    }

    @Test
    void 받기_문제는_공고_전보다_먼저_자격증마다_일정표로_이어_준다() {
        FetchState failed = new FetchState("1320", 2026, null, 0, CHECKED, "UNAVAILABLE");
        List<String> refresh = new ArrayList<>();
        List<ScheduleNotice> notices = HomeView.notices(List.of(
                schedule(COOK, year(2026, ok(2026), List.of(STAGE)), year(2027, ok(2027), List.of())),
                schedule(INFO, year(2026, failed, List.of()), year(2027, ok(2027), List.of()))),
                true, TODAY, refresh);

        assertEquals(List.of("failed", "not-announced"), notices.stream().map(ScheduleNotice::state).toList());
        ScheduleNotice problem = notices.get(0);
        assertEquals(2026, problem.year());
        assertEquals("정보처리기사", problem.certNames());
        assertEquals("1320", problem.jmCd());
        assertEquals("1320", problem.retryCerts());
        assertTrue(problem.detail().startsWith("마지막 시도: 12월 6일 02:10"));
    }

    @Test
    void 같은_까닭으로_묶인_실패는_다시_시도할_때_자격증을_모두_받는다() {
        // 같은 시각에 같은 까닭으로 실패하면(외부 API가 잠시 멈춤) 한 알림으로 묶인다
        FetchState cookFailed = new FetchState("7910", 2026, null, 0, CHECKED, "UNAVAILABLE");
        FetchState infoFailed = new FetchState("1320", 2026, null, 0, CHECKED, "UNAVAILABLE");
        List<ScheduleNotice> notices = HomeView.notices(List.of(
                schedule(COOK, year(2026, cookFailed, List.of())),
                schedule(INFO, year(2026, infoFailed, List.of()))),
                true, TODAY, new ArrayList<>());

        assertEquals(1, notices.size());
        assertNull(notices.get(0).jmCd());
        assertEquals("7910 1320", notices.get(0).retryCerts());
    }

    @Test
    void 예전_자료를_보여_주는_해도_다시_시도할_수_있다() {
        // 받아 둔 일정은 있지만 새로 받기에 실패한 경우 (stale)
        FetchState stale = new FetchState("7910", 2026, CHECKED.minusDays(3), 1, CHECKED, "UNAVAILABLE");
        List<ScheduleNotice> notices = HomeView.notices(List.of(schedule(COOK, year(2026, stale, List.of(STAGE)))),
                true, TODAY, new ArrayList<>());

        assertEquals("stale", notices.get(0).state());
        assertEquals("7910", notices.get(0).retryCerts());
    }

    @Test
    void 새로_받을_자격증은_두_해_모두_필요해도_한_번만() {
        List<String> refresh = new ArrayList<>();
        List<ScheduleNotice> notices = HomeView.notices(List.of(
                schedule(COOK, year(2026, null, List.of(), true), year(2027, null, List.of(), true))),
                true, TODAY, refresh);

        assertEquals(List.of("7910"), refresh);
        assertEquals(List.of("pending", "pending"), notices.stream().map(ScheduleNotice::state).toList());
        assertEquals("일정을 확인하는 중입니다", notices.get(0).text());
        assertFalse(notices.get(0).text().startsWith("2026"), "연도는 화면이 앞에 붙이므로 문장에 다시 쓰지 않는다");
    }

    private static MatchService.Result result(List<StoredSchedules.CertSchedule> schedules, List<ExamMatcher.Match> matches) {
        return new MatchService.Result(TODAY, List.of(COOK),
                List.of(new FreePeriod(1, "기말 뒤", LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 20))),
                List.of(), schedules, matches);
    }

    private static ExamMatcher.Match match(Kind kind) {
        ExamMatcher.FreeSpan span = new ExamMatcher.FreeSpan(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 20),
                List.of("기말 뒤"));
        ExamMatcher.Overlap overlap = new ExamMatcher.Overlap(ExamMatcher.OverlapType.FULL, 5,
                List.of(new ExamMatcher.Part(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18), 5, span)));
        LocalDate date = kind == Kind.CLOSED ? null : LocalDate.of(2026, 12, 9);
        return new ExamMatcher.Match(COOK, STAGE, overlap, new RegistrationStatus.Result(kind, date), CHECKED);
    }

    private static FetchState ok(int year) {
        return new FetchState("7910", year, CHECKED, 0, CHECKED, null);
    }

    private static StoredSchedules.Year year(int year, FetchState fetch, List<ExamStage> stages) {
        return year(year, fetch, stages, false);
    }

    private static StoredSchedules.Year year(int year, FetchState fetch, List<ExamStage> stages, boolean needsRefresh) {
        return new StoredSchedules.Year(year, fetch, stages, needsRefresh);
    }

    private static StoredSchedules.CertSchedule schedule(Cert cert, StoredSchedules.Year... years) {
        return new StoredSchedules.CertSchedule(cert, List.of(years));
    }
}
