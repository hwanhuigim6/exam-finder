package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.model.DateRange;
import com.examfinder.service.RegistrationStatus.Kind;
import com.examfinder.service.RegistrationStatus.Result;

/** PLAN.md 6.2 접수 상태. 날짜는 정보처리기사 2026년 1회 필기(1.12–1.15, 빈자리 1.24–1.25)와 실기(3.23–4.13)를 쓴다. */
class RegistrationStatusTest {

    private static final List<DateRange> WRITTEN = List.of(range("2026-01-12", "2026-01-15"), range("2026-01-24", "2026-01-25"));
    private static final List<DateRange> PRACTICAL = List.of(range("2026-03-23", "2026-04-13"));

    @Test
    void 접수_첫날과_마지막_날은_접수_중이고_마감일을_알려_준다() {
        assertEquals(new Result(Kind.OPEN, day("2026-01-15")), RegistrationStatus.of(WRITTEN, false, day("2026-01-12")));
        assertEquals(new Result(Kind.OPEN, day("2026-01-15")), RegistrationStatus.of(WRITTEN, false, day("2026-01-15")));
    }

    @Test
    void 첫_접수_전은_접수_예정이고_시작일을_알려_준다() {
        assertEquals(new Result(Kind.UPCOMING, day("2026-01-12")), RegistrationStatus.of(WRITTEN, false, day("2026-01-05")));
    }

    @Test
    void 두_접수_기간_사이의_날은_접수_중이_아니라_다음_기간의_접수_예정() {
        assertEquals(new Result(Kind.UPCOMING, day("2026-01-24")), RegistrationStatus.of(WRITTEN, false, day("2026-01-16")));
        assertEquals(new Result(Kind.OPEN, day("2026-01-25")), RegistrationStatus.of(WRITTEN, false, day("2026-01-24")));
    }

    @Test
    void 모든_접수_기간이_지나면_접수_끝() {
        assertEquals(new Result(Kind.CLOSED, null), RegistrationStatus.of(WRITTEN, false, day("2026-01-26")));
    }

    @Test
    void 접수_날짜가_없으면_미정() {
        assertEquals(new Result(Kind.UNKNOWN, null), RegistrationStatus.of(List.of(), false, day("2026-01-05")));
        assertEquals(new Result(Kind.UNKNOWN, null),
                RegistrationStatus.of(List.of(new DateRange(null, null)), false, day("2026-01-05")));
    }

    @Test
    void 합쳐서_온_접수_기간_안은_접수_중일_수_있음이고_앞뒤는_확실하게() {
        // 큐넷: 정기 3.23–3.26, 빈자리 4.12–4.13. 3.30은 실제로는 접수할 수 없는 날이다 (PLAN.md 7.1의 8번)
        assertEquals(new Result(Kind.MAYBE_OPEN, day("2026-04-13")), RegistrationStatus.of(PRACTICAL, true, day("2026-03-30")));
        assertEquals(new Result(Kind.MAYBE_OPEN, day("2026-04-13")), RegistrationStatus.of(PRACTICAL, true, day("2026-03-23")));
        assertEquals(new Result(Kind.UPCOMING, day("2026-03-23")), RegistrationStatus.of(PRACTICAL, true, day("2026-03-22")));
        assertEquals(new Result(Kind.CLOSED, null), RegistrationStatus.of(PRACTICAL, true, day("2026-04-14")));
    }

    @Test
    void 끝_날짜가_없는_접수는_시작한_뒤로_마감일_미정의_접수_중() {
        List<DateRange> openEnded = List.of(new DateRange(day("2026-01-12"), null));
        assertEquals(new Result(Kind.OPEN, null), RegistrationStatus.of(openEnded, false, day("2026-02-01")));
        assertEquals(new Result(Kind.UPCOMING, day("2026-01-12")), RegistrationStatus.of(openEnded, false, day("2026-01-11")));
    }

    @Test
    void 급한_순서는_접수_중과_접수_중일_수_있음을_마감순으로_섞고_예정_미정_끝() {
        List<Result> results = new ArrayList<>(List.of(
                new Result(Kind.CLOSED, null),
                new Result(Kind.UNKNOWN, null),
                new Result(Kind.UPCOMING, day("2026-02-01")),
                new Result(Kind.OPEN, null),
                new Result(Kind.OPEN, day("2026-01-20")),
                new Result(Kind.UPCOMING, day("2026-01-25")),
                new Result(Kind.MAYBE_OPEN, day("2026-01-18"))));
        results.sort(RegistrationStatus.MOST_URGENT_FIRST);
        assertEquals(List.of(
                new Result(Kind.MAYBE_OPEN, day("2026-01-18")),
                new Result(Kind.OPEN, day("2026-01-20")),
                new Result(Kind.OPEN, null),
                new Result(Kind.UPCOMING, day("2026-01-25")),
                new Result(Kind.UPCOMING, day("2026-02-01")),
                new Result(Kind.UNKNOWN, null),
                new Result(Kind.CLOSED, null)), results);
    }

    private static LocalDate day(String text) {
        return LocalDate.parse(text);
    }

    private static DateRange range(String start, String end) {
        return new DateRange(day(start), day(end));
    }
}
