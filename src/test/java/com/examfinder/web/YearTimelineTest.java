package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FreePeriod;

/** 한 줄 일정표의 위치(%) 계산. 1월 1일이 0, 한 해가 100이다. */
class YearTimelineTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    @Test
    void 하루짜리_막대는_한_해의_날_수로_나눈_너비다() {
        // 2026년은 365일: 하루 = 100 / 365 = 0.274%
        assertEquals(new YearTimeline.Bar("0.000", "0.274"), YearTimeline.bar(2026, day("2026-01-01"), day("2026-01-01")));
        assertEquals(new YearTimeline.Bar("99.726", "0.274"), YearTimeline.bar(2026, day("2026-12-31"), day("2026-12-31")));
    }

    @Test
    void 윤년은_366일로_나눈다() {
        assertEquals(new YearTimeline.Bar("99.727", "0.273"), YearTimeline.bar(2028, day("2028-12-31"), day("2028-12-31")));
    }

    @Test
    void 해를_넘는_기간은_그_해_안의_부분만_그린다() {
        // 12월 28일(그 해 362번째 날)–다음 해 1월 5일 → 2026년에는 12월 28–31일 4일, 2027년에는 1월 1–5일 5일
        assertEquals(new YearTimeline.Bar("98.904", "1.096"), YearTimeline.bar(2026, day("2026-12-28"), day("2027-01-05")));
        assertEquals(new YearTimeline.Bar("0.000", "1.370"), YearTimeline.bar(2027, day("2026-12-28"), day("2027-01-05")));
    }

    @Test
    void 그_해에_하루도_들지_않으면_그리지_않는다() {
        assertNull(YearTimeline.bar(2026, day("2027-01-02"), day("2027-01-09")));
    }

    @Test
    void 달_눈금은_각_달_1일의_위치다() {
        YearTimeline t = YearTimeline.of(2026, List.of(), List.of(), TODAY);

        assertEquals(12, t.months().size());
        assertEquals(new YearTimeline.Month(1, "0.000"), t.months().get(0));
        assertEquals(new YearTimeline.Month(2, "8.493"), t.months().get(1)); // 31 / 365
        assertEquals(new YearTimeline.Month(12, "91.507"), t.months().get(11)); // 334 / 365
    }

    @Test
    void 단계마다_접수_시험_발표를_한_줄에_둔다() {
        ExamStage stage = new ExamStage(2026, 1, "필기", false,
                List.of(range("2026-01-12", "2026-01-15"), range("2026-01-24", "2026-01-25")), false,
                range("2026-01-30", "2026-03-03"), day("2026-03-11"));
        YearTimeline.Row row = YearTimeline.of(2026, List.of(stage), List.of(), TODAY).rows().get(0);

        assertEquals("1회 필기", row.label());
        assertTrue(row.ended());
        assertEquals(2, row.registrations().size(), "빈자리 추가접수도 막대 하나로 그린다");
        assertEquals("7.945", row.exam().left()); // 1월 30일 = 29 / 365
        assertEquals(YearTimeline.percent(YearTimeline.leftOf(day("2026-03-11"))), row.announceLeft());
    }

    @Test
    void 다음_해_발표일과_모르는_날짜는_그리지_않는다() {
        // 4회 실기: 시험은 12월, 발표는 다음 해. 시험 끝 날짜를 모르면 시작일 하루로 그린다.
        ExamStage stage = new ExamStage(2026, 4, "실기", true, List.of(), true,
                new DateRange(day("2026-12-20"), null), day("2027-01-15"));
        YearTimeline.Row row = YearTimeline.of(2026, List.of(stage), List.of(), TODAY).rows().get(0);

        assertEquals(List.of(), row.registrations());
        assertEquals("0.274", row.exam().width());
        assertNull(row.announceLeft());
        assertFalse(row.ended(), "끝 날짜를 모르면 끝났다고 하지 않는다");

        ExamStage noDate = new ExamStage(2026, 5, "실기", true, List.of(), true, new DateRange(null, null), null);
        assertNull(YearTimeline.of(2026, List.of(noDate), List.of(), TODAY).rows().get(0).exam());
    }

    @Test
    void 비는_기간은_그_해에_걸친_것만_오늘은_그_해일_때만() {
        List<FreePeriod> periods = List.of(
                new FreePeriod(1, "겨울방학", day("2026-12-21"), day("2027-02-28")),
                new FreePeriod(2, "여름방학", day("2027-06-21"), day("2027-08-29")));

        YearTimeline y2026 = YearTimeline.of(2026, List.of(), periods, TODAY);
        YearTimeline y2027 = YearTimeline.of(2027, List.of(), periods, TODAY);

        assertEquals(1, y2026.freeBars().size());
        assertEquals(2, y2027.freeBars().size());
        assertEquals(YearTimeline.percent(YearTimeline.leftOf(TODAY)), y2026.todayLeft());
        assertNull(y2027.todayLeft());
    }

    @Test
    void 단계가_열둘을_넘으면_얇게_그린다() {
        ExamStage stage = new ExamStage(2026, 1, "필기", false, List.of(), false, range("2026-03-02", "2026-03-06"), null);
        assertFalse(YearTimeline.of(2026, Collections.nCopies(12, stage), List.of(), TODAY).compact());
        assertTrue(YearTimeline.of(2026, Collections.nCopies(13, stage), List.of(), TODAY).compact());
    }

    @Test
    void 퍼센트는_나라_설정과_관계없이_점으로_쓴다() {
        // 독일어 설정 등에서 String.format이 "8,493"을 만들면 CSS가 깨진다
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertEquals("8.493", YearTimeline.percent(31 * 100.0 / 365));
        } finally {
            Locale.setDefault(before);
        }
    }

    private static LocalDate day(String text) {
        return LocalDate.parse(text);
    }

    private static DateRange range(String start, String end) {
        return new DateRange(day(start), day(end));
    }
}
