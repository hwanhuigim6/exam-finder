package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.model.DateRange;
import com.examfinder.service.ExamFinder;
import com.examfinder.service.ExamFinder.YearCoverage;

/** 시험 찾기에서 기간을 골랐을 때의 글자 (PLAN.md 12장 결정 6). */
class FinderViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    private static final DateRange WINTER = new DateRange(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 2, 28));

    @Test
    void 함께_저장할_기간의_이름은_시작과_끝의_월일() {
        assertEquals("비는 기간 12.21–2.28", FinderView.savedName(WINTER));
    }

    @Test
    void 고른_기간의_글자() {
        FinderView v = FinderView.of(result(0, List.of(), List.of()), TODAY, true);
        assertEquals("2026-12-21", v.from());
        assertEquals("2027-02-28", v.to());
        assertEquals("2026년 12월 21일 (월) – 2027년 2월 28일 (일)", v.rangeText());
        assertEquals("70일", v.daysText());
    }

    @Test
    void 받는_중인_종목과_내년_일정이_적은_것을_알린다() {
        List<String> notices = FinderView.notices(result(12,
                List.of(new YearCoverage(2026, 613, 600, 590), new YearCoverage(2027, 613, 30, 3)), List.of()),
                TODAY, true);
        assertEquals(List.of(
                "12개 종목은 일정을 아직 받는 중이라 결과에서 빠져 있을 수 있습니다. 서버가 1시간마다 100개씩, 하루 700개까지 받고 있습니다.",
                "2027년 일정이 나온 자격증은 613개 중 3개뿐입니다. 나머지 자격증의 2027년 시험은 일정이 공고되어야 찾을 수 있습니다."),
                notices, "올해(2026)는 일정이 거의 다 나와 있으므로 공고 전 안내를 하지 않는다");
    }

    @Test
    void 인증키가_없는_서버는_새로_받지_않는다고_알린다() {
        List<String> notices = FinderView.notices(result(2, List.of(), List.of()), TODAY, false);
        assertEquals(List.of("2개 종목은 저장된 일정이 없어 결과에서 빠져 있을 수 있습니다. 이 서버에는 인증키가 없어 새로 받지 않습니다."),
                notices);
    }

    @Test
    void 내년_일정이_모두_나왔으면_알리지_않고_받지_않는_해는_알린다() {
        List<String> notices = FinderView.notices(result(0, List.of(new YearCoverage(2027, 5, 5, 5)), List.of(2028)),
                TODAY, true);
        assertEquals(List.of("2028년 시험은 찾지 않았습니다. 일정은 올해와 내년 것만 받습니다."), notices);
    }

    @Test
    void 기준_시각은_같은_날이면_날짜를_한_번만_쓴다() {
        LocalDateTime morning = LocalDateTime.of(2026, 12, 6, 11, 0);
        assertEquals("12월 6일 11:00–13:05에 받은 일정으로 찾았습니다",
                FinderView.basisText(morning, LocalDateTime.of(2026, 12, 6, 13, 5), TODAY));
        assertEquals("12월 5일 09:30 – 12월 6일 11:00에 받은 일정으로 찾았습니다",
                FinderView.basisText(LocalDateTime.of(2026, 12, 5, 9, 30), morning, TODAY));
        assertEquals("12월 6일 11:00에 받은 일정으로 찾았습니다", FinderView.basisText(morning, morning, TODAY));
        assertNull(FinderView.basisText(null, null, TODAY));
    }

    @Test
    void 기준_시각이_다른_해면_연도를_쓴다() {
        // 제출할 때 넣은 일정(2026년 12월)을 2027년에 여는 경우
        assertEquals("2026년 12월 20일 10:00 – 2026년 12월 21일 09:00에 받은 일정으로 찾았습니다",
                FinderView.basisText(LocalDateTime.of(2026, 12, 20, 10, 0), LocalDateTime.of(2026, 12, 21, 9, 0),
                        LocalDate.of(2027, 1, 4)));
    }

    private static ExamFinder.Result result(int missing, List<YearCoverage> coverage, List<Integer> unsupported) {
        return new ExamFinder.Result(WINTER, List.of(), List.of(), missing, coverage, unsupported, null, null);
    }
}
