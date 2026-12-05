package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;
import com.examfinder.service.StoredSchedules;

/** PLAN.md 4장 "상태별로 보여 줄 것". 받지 못한 해가 "시험 없음"처럼 보이지 않는지 본다. */
class ScheduleYearViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    private static final LocalDateTime SUCCEEDED = LocalDateTime.of(2026, 12, 6, 2, 10);
    private static final LocalDateTime FAILED = LocalDateTime.of(2026, 12, 6, 14, 5);
    private static final List<ExamStage> STAGES = List.of(new ExamStage(2027, 1, "필기", false,
            List.of(new DateRange(LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 15))), false,
            new DateRange(LocalDate.of(2027, 2, 7), LocalDate.of(2027, 3, 4)), LocalDate.of(2027, 3, 11)));

    @Test
    void 한_번도_받지_않았고_인증키가_있으면_확인하는_중() {
        ScheduleYearView view = ScheduleYearView.of(year(null, List.of(), true), true, TODAY);
        assertEquals("pending", view.state());
        assertEquals("일정을 확인하는 중입니다", view.headline());
        assertTrue(view.needsRefresh());
        assertFalse(view.canRetry());
    }

    @Test
    void 한_번도_받지_않았고_인증키가_없으면_받지_못했다고_까닭과_함께() {
        ScheduleYearView view = ScheduleYearView.of(year(null, List.of(), true), false, TODAY);
        assertEquals("failed", view.state());
        assertEquals("일정을 받지 못했습니다", view.headline());
        assertTrue(view.problem().contains("인증키"));
        assertFalse(view.needsRefresh(), "인증키가 없으면 화면이 새로 받으려 하지 않는다");
        assertFalse(view.canRetry(), "다시 시도해도 받을 수 없으므로 버튼을 보여 주지 않는다");
    }

    @Test
    void 받았는데_0건이면_공고_전이고_시험_없음이라고_하지_않는다() {
        FetchState fetch = new FetchState("1320", 2027, SUCCEEDED, 0, SUCCEEDED, null);
        ScheduleYearView view = ScheduleYearView.of(year(fetch, List.of(), false), true, TODAY);
        assertEquals("not-announced", view.state());
        assertEquals("2027년 일정이 아직 없습니다", view.headline());
        assertEquals("하루에 한 번 확인합니다 · 마지막 확인: 12월 6일 02:10", view.detail());
        assertFalse(view.canRetry());
    }

    @Test
    void 인증키가_없으면_하루에_한_번_확인한다고_하지_않는다() {
        FetchState fetch = new FetchState("1320", 2027, SUCCEEDED, 0, SUCCEEDED, null);
        ScheduleYearView view = ScheduleYearView.of(year(fetch, List.of(), false), false, TODAY);
        assertEquals("마지막 확인: 12월 6일 02:10", view.detail());
    }

    @Test
    void 받은_일정이_있으면_받은_시각만_작게_보여_준다() {
        FetchState fetch = new FetchState("1320", 2027, SUCCEEDED, 1, SUCCEEDED, null);
        ScheduleYearView view = ScheduleYearView.of(year(fetch, STAGES, false), true, TODAY);
        assertEquals("ok", view.state());
        assertNull(view.headline());
        assertEquals("12월 6일 02:10에 받은 일정입니다", view.detail());
        assertEquals(1, view.stages().size());
        assertEquals("1회 필기", view.stages().get(0).title());
    }

    @Test
    void 한_번도_받지_못했으면_까닭과_마지막_시도_시각과_다시_시도() {
        FetchState fetch = new FetchState("1320", 2027, null, 0, FAILED, "QUOTA_EXCEEDED");
        ScheduleYearView view = ScheduleYearView.of(year(fetch, List.of(), false), true, TODAY);
        assertEquals("failed", view.state());
        assertEquals("일정을 받지 못했습니다", view.headline());
        assertEquals("마지막 시도: 12월 6일 14:05", view.detail());
        assertEquals("오늘은 새 일정을 더 받을 수 없습니다 (하루 호출 한도).", view.problem());
        assertTrue(view.canRetry());
    }

    @Test
    void 알_수_없는_실패_이름은_잠시_후_다시_시도로_보여_준다() {
        FetchState fetch = new FetchState("1320", 2027, null, 0, FAILED, "NO_SUCH_KIND");
        ScheduleYearView view = ScheduleYearView.of(year(fetch, List.of(), false), true, TODAY);
        assertEquals("일정을 받지 못했습니다. 잠시 후 다시 시도하세요.", view.problem());
    }

    @Test
    void 새로_받지_못했지만_예전_일정이_있으면_예전_것을_받은_시각과_함께() {
        LocalDateTime earlier = LocalDateTime.of(2026, 12, 5, 9, 0);
        FetchState fetch = new FetchState("1320", 2027, earlier, 1, FAILED, "UNAVAILABLE");
        ScheduleYearView view = ScheduleYearView.of(year(fetch, STAGES, false), true, TODAY);
        assertEquals("stale", view.state());
        assertEquals("새 일정을 받지 못했습니다", view.headline());
        assertEquals("12월 5일 09:00에 받은 일정을 보여 줍니다.", view.detail());
        assertEquals(1, view.stages().size());
        assertTrue(view.canRetry());
    }

    @Test
    void 새로_받지_못했고_예전에도_0건이면_그때_공고_전이었다고() {
        LocalDateTime earlier = LocalDateTime.of(2026, 12, 5, 9, 0);
        FetchState fetch = new FetchState("1320", 2027, earlier, 0, FAILED, "UNAVAILABLE");
        ScheduleYearView view = ScheduleYearView.of(year(fetch, List.of(), false), true, TODAY);
        assertEquals("stale", view.state());
        assertEquals("새 일정을 확인하지 못했습니다", view.headline());
        assertEquals("12월 5일 09:00에 확인했을 때는 2027년 일정이 아직 없었습니다.", view.detail());
    }

    @Test
    void 인증키가_없으면_다시_시도를_보여_주지_않는다() {
        FetchState fetch = new FetchState("1320", 2027, null, 0, FAILED, "KEY_REJECTED");
        ScheduleYearView view = ScheduleYearView.of(year(fetch, List.of(), true), false, TODAY);
        assertFalse(view.canRetry());
        assertFalse(view.needsRefresh());
    }

    @Test
    void 받은_시각이_다른_해면_연도를_붙인다() {
        assertEquals("2025년 12월 31일 23:00", ScheduleYearView.timeText(LocalDateTime.of(2025, 12, 31, 23, 0), TODAY));
        assertEquals("1월 2일 08:30", ScheduleYearView.timeText(LocalDateTime.of(2026, 1, 2, 8, 30), TODAY));
    }

    private static StoredSchedules.Year year(FetchState fetch, List<ExamStage> stages, boolean needsRefresh) {
        return new StoredSchedules.Year(2027, fetch, stages, needsRefresh);
    }
}
