package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;

class StageViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    @Test
    void 같은_해의_날짜는_연도_없이_쓴다() {
        assertEquals("2.7 (토) – 3.4 (수)", StageView.rangeText(range("2026-02-07", "2026-03-04"), 2026));
    }

    @Test
    void 시험_연도와_다른_해의_날짜에는_연도를_붙인다() {
        // 2027년 시험의 원서접수가 2026년 12월에 시작하는 경우
        assertEquals("2026.12.30 (수) – 1.2 (토)", StageView.rangeText(range("2026-12-30", "2027-01-02"), 2027));
    }

    @Test
    void 하루짜리는_날짜_하나만_쓴다() {
        assertEquals("4.18 (일)", StageView.rangeText(range("2027-04-18", "2027-04-18"), 2027));
    }

    @Test
    void 빈_날짜는_미정으로_쓴다() {
        assertEquals("날짜 미정", StageView.rangeText(new DateRange(null, null), 2026));
        assertEquals("날짜 미정", StageView.rangeText(null, 2026));
        assertEquals("3.11 (수) – 미정", StageView.rangeText(new DateRange(LocalDate.of(2026, 3, 11), null), 2026));
        assertEquals("날짜 미정", StageView.dateText(null, 2026));
    }

    @Test
    void 제목은_회차와_단계_이름이고_접수_기간이_없으면_미정_하나() {
        ExamStage stage = new ExamStage(2026, 37, "1차", false, List.of(), true, range("2026-10-31", "2026-10-31"), null);
        StageView view = StageView.of(stage, TODAY);
        assertEquals("37회 1차", view.title());
        assertEquals(List.of("날짜 미정"), view.registrationTexts());
        assertEquals("날짜 미정", view.announceText());
        assertNull(view.registrationNote(), "날짜가 없으면 합친 기간이라는 설명도 붙이지 않는다");
    }

    @Test
    void 추가접수가_있으면_접수_기간을_합치지_않고_따로_쓴다() {
        ExamStage stage = new ExamStage(2026, 1, "필기", false,
                List.of(range("2026-01-12", "2026-01-15"), range("2026-01-24", "2026-01-25")), false,
                range("2026-02-07", "2026-03-04"), LocalDate.of(2026, 3, 11));
        StageView view = StageView.of(stage, TODAY);
        assertEquals(List.of("1.12 (월) – 1.15 (목)", "1.24 (토) – 1.25 (일)"), view.registrationTexts());
        assertNull(view.registrationNote());
        assertNull(view.announceNote(), "필기 발표일은 큐넷과 같다");
    }

    @Test
    void 실기는_합쳐진_접수_기간과_종목별_발표일을_알린다() {
        ExamStage stage = new ExamStage(2026, 1, "실기", true, List.of(range("2026-03-23", "2026-04-13")), true,
                range("2026-04-18", "2026-05-06"), LocalDate.of(2026, 6, 5));
        StageView view = StageView.of(stage, TODAY);
        assertEquals(List.of("3.23 (월) – 4.13 (월)"), view.registrationTexts());
        assertEquals(StageView.MERGED_REGISTRATION_NOTE, view.registrationNote());
        assertEquals(StageView.PRACTICAL_ANNOUNCE_NOTE, view.announceNote());
    }

    @Test
    void 전문자격은_접수_기간만_알리고_발표일은_그대로() {
        ExamStage stage = new ExamStage(2026, 37, "1차", false, List.of(range("2026-08-03", "2026-10-02")), true,
                range("2026-10-31", "2026-10-31"), LocalDate.of(2026, 12, 2));
        StageView view = StageView.of(stage, TODAY);
        assertEquals(StageView.MERGED_REGISTRATION_NOTE, view.registrationNote());
        assertNull(view.announceNote());
    }

    @Test
    void 시험_마지막_날이_오늘보다_앞이면_끝난_시험이다() {
        assertTrue(StageView.ended(range("2026-11-01", "2026-12-05"), TODAY));
        assertFalse(StageView.ended(range("2026-11-01", "2026-12-06"), TODAY), "마지막 날 당일은 아직 끝나지 않음");
        assertFalse(StageView.ended(new DateRange(LocalDate.of(2026, 12, 1), null), TODAY), "끝 날짜를 모르면 아직 시험 중일 수 있음");
        assertFalse(StageView.ended(new DateRange(null, null), TODAY), "날짜를 모르면 끝났다고 하지 않는다");
        assertFalse(StageView.ended(null, TODAY));
    }

    private static DateRange range(String start, String end) {
        return new DateRange(LocalDate.parse(start), LocalDate.parse(end));
    }
}
