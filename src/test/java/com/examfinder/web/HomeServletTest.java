package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.examfinder.service.PeriodRules;

/** [예시로 둘러보기]가 넣는 "오늘부터 3개월" 기간. */
class HomeServletTest {

    @Test
    void 끝나는_날을_포함해_3개월이다() {
        assertEquals(LocalDate.parse("2027-03-05"), HomeServlet.samplePeriodEnd(LocalDate.parse("2026-12-06")));
    }

    @Test
    void 짧은_달로_넘어가면_그_달의_마지막_날_하루_전이다() {
        // 11월 30일 + 3개월 = 2월 30일이 없으므로 2월 28일, 거기서 하루 전
        assertEquals(LocalDate.parse("2027-02-27"), HomeServlet.samplePeriodEnd(LocalDate.parse("2026-11-30")));
        // 윤년이면 2월 29일의 하루 전
        assertEquals(LocalDate.parse("2028-02-28"), HomeServlet.samplePeriodEnd(LocalDate.parse("2027-11-30")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "2026-12-06", "2026-11-30", "2027-11-30", "2028-02-29", "2026-12-31" })
    void 비는_기간_추가_규칙을_통과한다(String todayText) {
        // 화면의 버튼이 POST /api/periods로 보내는 값이 400이 되지 않는지 같은 규칙으로 확인한다
        LocalDate today = LocalDate.parse(todayText);
        LocalDate end = HomeServlet.samplePeriodEnd(today);
        assertDoesNotThrow(() -> PeriodRules.check(HomeServlet.SAMPLE_PERIOD_NAME, today.toString(), end.toString(), today));
    }
}
