package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.examfinder.model.FreePeriod;

class PeriodViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void 같은_해면_끝_날짜의_연도를_생략한다() {
        assertEquals("2027년 2월 1일 (월) – 2월 28일 (일)",
                PeriodView.rangeText(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)));
    }

    @Test
    void 해가_바뀌면_끝_날짜에도_연도를_쓴다() {
        assertEquals("2026년 12월 21일 (월) – 2027년 1월 3일 (일)",
                PeriodView.rangeText(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 3)));
    }

    @Test
    void 하루짜리는_날짜_하나만_쓴다() {
        assertEquals("2027년 1월 10일 (일)", PeriodView.rangeText(LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 10)));
    }

    @Test
    void 상태는_오늘과_비교해_정한다() {
        assertEquals("내일 시작", view("2026-12-06", "2026-12-10").stateText());
        assertEquals("12일 뒤 시작", view("2026-12-17", "2026-12-20").stateText());
        assertEquals("지금 비어 있음", view("2026-12-05", "2026-12-05").stateText());
        assertEquals("지금 비어 있음", view("2026-12-01", "2026-12-31").stateText());
        assertEquals("지난 기간", view("2026-11-01", "2026-12-04").stateText());
    }

    @Test
    void 일수는_시작과_끝을_모두_센다() {
        assertEquals("28일", view("2027-02-01", "2027-02-28").daysText());
    }

    private static PeriodView view(String start, String end) {
        return PeriodView.of(new FreePeriod(1, "기간", LocalDate.parse(start), LocalDate.parse(end)), TODAY);
    }
}
