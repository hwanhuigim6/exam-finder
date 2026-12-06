package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.examfinder.model.DateRange;

class PeriodRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void 정상_입력은_이름의_앞뒤_공백을_지우고_통과한다() throws Exception {
        PeriodRules.Valid v = PeriodRules.check("  겨울방학 ", "2027-02-01", "2027-02-28", TODAY);
        assertEquals("겨울방학", v.name());
        assertEquals(LocalDate.of(2027, 2, 1), v.startDate());
        assertEquals(LocalDate.of(2027, 2, 28), v.endDate());
    }

    @Test
    void 하루짜리_기간도_넣을_수_있다() throws Exception {
        PeriodRules.Valid v = PeriodRules.check("휴가", "2027-01-10", "2027-01-10", TODAY);
        assertEquals(1, PeriodRules.days(v.startDate(), v.endDate()));
    }

    @Test
    void 이름이_비면_거절한다() {
        assertCode("NAME_REQUIRED", "   ", "2027-02-01", "2027-02-28");
        assertCode("NAME_REQUIRED", null, "2027-02-01", "2027-02-28");
    }

    @Test
    void 이름은_30자까지이고_이모지도_한_글자로_센다() throws Exception {
        String thirty = "가".repeat(29) + "😀";
        assertEquals(thirty, PeriodRules.check(thirty, "2027-02-01", "2027-02-28", TODAY).name());
        assertCode("NAME_TOO_LONG", "가".repeat(31), "2027-02-01", "2027-02-28");
    }

    @Test
    void 날짜가_없거나_형식이_다르면_거절한다() {
        assertCode("DATE_REQUIRED", "방학", "", "2027-02-28");
        assertCode("INVALID_DATE", "방학", "2027-2-1", "2027-02-28");
        assertCode("INVALID_DATE", "방학", "2027/02/01", "2027-02-28");
    }

    @Test
    void 달력에_없는_날짜는_고쳐_주지_않고_거절한다() {
        assertCode("INVALID_DATE", "방학", "2027-02-29", "2027-03-10");
        assertCode("INVALID_DATE", "방학", "2027-02-01", "2027-02-30");
    }

    @Test
    void 끝나는_날이_시작보다_빠르면_거절한다() {
        assertCode("INVALID_PERIOD", "방학", "2027-02-28", "2027-02-01");
    }

    @Test
    void 이미_끝난_기간은_거절하고_오늘_끝나는_기간은_받는다() throws Exception {
        assertCode("PERIOD_ENDED", "방학", "2026-11-01", "2026-12-04");
        PeriodRules.check("오늘까지", "2026-11-01", "2026-12-05", TODAY);
    }

    @Test
    void 기간은_366일까지_받는다() throws Exception {
        // 2028년은 윤년이다: 1월 1일–12월 31일 = 366일
        PeriodRules.check("일 년", "2028-01-01", "2028-12-31", TODAY);
        assertCode("PERIOD_TOO_LONG", "일 년 하루", "2028-01-01", "2029-01-01");
    }

    @Test
    void 시험_찾기의_기간은_둘_다_비면_고르지_않은_것이고_하나만_있으면_거절한다() throws Exception {
        assertNull(PeriodRules.optionalRange(null, null, TODAY));
        assertNull(PeriodRules.optionalRange("", " ", TODAY));
        assertEquals("DATE_REQUIRED", assertThrows(InvalidInputException.class,
                () -> PeriodRules.optionalRange("2027-01-01", "", TODAY)).code());
        assertEquals("DATE_REQUIRED", assertThrows(InvalidInputException.class,
                () -> PeriodRules.optionalRange(null, "2027-01-01", TODAY)).code());
    }

    @Test
    void 시험_찾기의_기간도_기간_추가와_같은_규칙으로_검사한다() throws Exception {
        assertEquals(new DateRange(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 2, 28)),
                PeriodRules.optionalRange("2026-12-21", "2027-02-28", TODAY));
        // 이미 시작한 기간(방학 중)도 끝나지 않았으면 찾을 수 있다
        assertEquals(new DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
                PeriodRules.optionalRange("2026-12-01", "2026-12-31", TODAY));
        assertEquals("PERIOD_ENDED", assertThrows(InvalidInputException.class,
                () -> PeriodRules.optionalRange("2026-11-01", "2026-12-04", TODAY)).code());
        assertEquals("INVALID_DATE", assertThrows(InvalidInputException.class,
                () -> PeriodRules.optionalRange("2027-02-30", "2027-03-01", TODAY)).code());
        assertEquals("PERIOD_TOO_LONG", assertThrows(InvalidInputException.class,
                () -> PeriodRules.optionalRange("2028-01-01", "2029-01-01", TODAY)).code());
    }

    private static void assertCode(String code, String name, String start, String end) {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> PeriodRules.check(name, start, end, TODAY));
        assertEquals(code, e.code());
    }
}
