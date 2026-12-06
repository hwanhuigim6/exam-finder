package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.examfinder.Samples;
import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.ExamMatcher.FreeSpan;
import com.examfinder.service.ExamMatcher.Match;
import com.examfinder.service.ExamMatcher.Overlap;
import com.examfinder.service.ExamMatcher.OverlapType;
import com.examfinder.service.ExamMatcher.Part;
import com.examfinder.service.RegistrationStatus.Kind;

/** PLAN.md 6.1 겹침 판정. 예 2·3은 4단계 설계에서 손으로 계산한 값과 견준다 (docs/NOTES.md 4단계). */
class ExamMatcherTest {

    private static final Cert INFO_ENGINEER = new Cert("1320", "정보처리기사", "T", "기사", "정보통신", "정보기술");
    private static final Cert REALTOR = new Cert("9630", "공인중개사", "S", "전문자격", null, null);
    private static final LocalDateTime FETCHED = LocalDateTime.of(2026, 1, 2, 9, 0);

    // ── 손으로 계산한 예 ─────────────────────────────

    @Test
    void 예2_정보처리기사_겨울방학은_1회_필기와_28일_일부_겹치고_접수는_7일_뒤() {
        // 오늘 2026-01-05, 비는 기간 2.1–2.28. 1회 필기 시험 기간 1.30–3.3, 접수 1.12–1.15와 1.24–1.25
        List<Match> matches = ExamMatcher.match(List.of(sample(INFO_ENGINEER, "schedule-2026-T-1320.json", "T")),
                List.of(period(1, "겨울방학", "2026-02-01", "2026-02-28")), day("2026-01-05"));

        assertEquals(1, matches.size(), "2월과 겹치는 단계는 1회 필기뿐");
        Match m = matches.get(0);
        assertEquals("1회 필기", m.stage().round() + "회 " + m.stage().name());
        assertEquals(OverlapType.PARTIAL, m.overlap().type());
        assertEquals(28, m.overlap().days());
        Part part = m.overlap().parts().get(0);
        assertEquals(List.of(day("2026-02-01"), day("2026-02-28")), List.of(part.start(), part.end()));
        assertEquals(List.of("겨울방학"), part.span().names());
        assertEquals(new RegistrationStatus.Result(Kind.UPCOMING, day("2026-01-12")), m.registration());
        assertEquals(FETCHED, m.fetchedAt());
    }

    @Test
    void 예3_공인중개사_이어지는_휴가_둘은_합쳐져_1차_2차_모두_내내_비어_있고_접수_중일_수_있음() {
        // 오늘 2026-09-15, "휴가 앞" 10.28–10.30과 "휴가 뒤" 10.31–11.2. 1차·2차 시험 10.31, 접수 8.3–10.2(합쳐서 옴)
        List<Match> matches = ExamMatcher.match(List.of(sample(REALTOR, "schedule-2026-S-9630.json", "S")),
                List.of(period(1, "휴가 앞", "2026-10-28", "2026-10-30"), period(2, "휴가 뒤", "2026-10-31", "2026-11-02")),
                day("2026-09-15"));

        assertEquals(List.of("1차", "2차"), matches.stream().map(m -> m.stage().name()).toList());
        for (Match m : matches) {
            assertEquals(OverlapType.FULL, m.overlap().type());
            assertEquals(1, m.overlap().days());
            FreeSpan span = m.overlap().parts().get(0).span();
            assertEquals(List.of(day("2026-10-28"), day("2026-11-02")), List.of(span.start(), span.end()));
            assertEquals(List.of("휴가 앞", "휴가 뒤"), span.names());
            assertEquals(new RegistrationStatus.Result(Kind.MAYBE_OPEN, day("2026-10-02")), m.registration());
        }
    }

    // ── 겹침 판정의 경계 (PLAN.md 9장) ────────────────

    @Test
    void 비는_기간이_시험_기간을_모두_포함하면_내내_비어_있음() {
        Overlap o = overlap("2026-04-18", "2026-05-06", "2026-04-01", "2026-05-31", "2026-03-01").orElseThrow();
        assertEquals(OverlapType.FULL, o.type());
        assertEquals(19, o.days());
    }

    @Test
    void 마지막_날과_시험_첫날이_같으면_1일_겹침() {
        Overlap o = overlap("2026-04-18", "2026-05-06", "2026-04-10", "2026-04-18", "2026-03-01").orElseThrow();
        assertEquals(OverlapType.PARTIAL, o.type());
        assertEquals(1, o.days());
    }

    @Test
    void 하루_앞에서_끝나면_겹치지_않는다() {
        assertTrue(overlap("2026-04-18", "2026-05-06", "2026-04-10", "2026-04-17", "2026-03-01").isEmpty());
    }

    @Test
    void 이미_끝난_시험은_판정하지_않는다() {
        assertTrue(overlap("2026-04-18", "2026-05-06", "2026-04-01", "2026-05-31", "2026-05-07").isEmpty());
    }

    @Test
    void 시험_날짜가_비어_있으면_판정하지_않는다() {
        List<FreeSpan> spans = ExamMatcher.freeSpans(List.of(period(1, "방학", "2026-01-01", "2026-12-31")), day("2026-01-01"));
        assertTrue(ExamMatcher.overlap(new DateRange(null, null), spans, day("2026-01-01")).isEmpty());
        assertTrue(ExamMatcher.overlap(new DateRange(day("2026-03-01"), null), spans, day("2026-01-01")).isEmpty());
        assertTrue(ExamMatcher.overlap(null, spans, day("2026-01-01")).isEmpty());
    }

    @Test
    void 지난_날은_겹치는_날로_세지_않는다() {
        // 오늘 2.10: 2.1–2.9는 이미 지났으므로 2.10–2.28만 센다
        Overlap o = overlap("2026-01-30", "2026-03-03", "2026-02-01", "2026-02-28", "2026-02-10").orElseThrow();
        assertEquals(19, o.days());
        assertEquals(day("2026-02-10"), o.parts().get(0).start());
    }

    @Test
    void 시험_중이면_남은_날을_모두_덮을_때_내내_비어_있음() {
        Overlap o = overlap("2026-01-30", "2026-02-20", "2026-02-01", "2026-02-28", "2026-02-10").orElseThrow();
        assertEquals(OverlapType.FULL, o.type());
        assertEquals(11, o.days());
    }

    @Test
    void 떨어진_두_기간에_걸치면_부분이_둘이고_날_수를_더한다() {
        List<FreeSpan> spans = ExamMatcher.freeSpans(List.of(period(1, "설", "2026-02-01", "2026-02-05"),
                period(2, "봄방학", "2026-02-20", "2026-02-28")), day("2026-01-05"));
        Overlap o = ExamMatcher.overlap(range("2026-01-30", "2026-03-03"), spans, day("2026-01-05")).orElseThrow();
        assertEquals(OverlapType.PARTIAL, o.type());
        assertEquals(14, o.days());
        assertEquals(List.of("설", "봄방학"), o.parts().stream().map(p -> p.span().names().get(0)).toList());
    }

    @Test
    void 필기_없이_실기만_있는_0회도_다른_단계처럼_판정한다() {
        StoredSchedules.CertSchedule electric = sample(new Cert("7780", "전기기능사", "T", "기능사", "전기.전자", "전기"),
                "schedule-2026-T-7780.json", "T");
        ExamStage zero = electric.years().get(0).stages().stream().filter(s -> s.round() == 0).findFirst().orElseThrow();
        List<Match> matches = ExamMatcher.match(List.of(electric),
                List.of(new FreePeriod(1, "시험 기간", zero.exam().start(), zero.exam().end())),
                zero.exam().start().minusDays(30));
        assertTrue(matches.stream().anyMatch(m -> m.stage().round() == 0 && m.overlap().type() == OverlapType.FULL));
    }

    // ── 비는 기간 합치기 ─────────────────────────────

    @Test
    void 겹치거나_이어지는_기간은_합치고_하루라도_떨어지면_따로() {
        List<FreeSpan> spans = ExamMatcher.freeSpans(List.of(
                period(1, "가", "2026-02-01", "2026-02-10"),
                period(2, "나", "2026-02-05", "2026-02-20"),   // 가와 겹침
                period(3, "다", "2026-02-21", "2026-02-25"),   // 나의 다음 날 시작: 이어짐
                period(4, "라", "2026-02-27", "2026-03-01")),  // 하루(2.26) 떨어짐
                day("2026-01-05"));
        assertEquals(List.of(
                new FreeSpan(day("2026-02-01"), day("2026-02-25"), List.of("가", "나", "다")),
                new FreeSpan(day("2026-02-27"), day("2026-03-01"), List.of("라"))), spans);
    }

    @Test
    void 안에_들어간_기간과_같은_이름은_한_번만_쓴다() {
        List<FreeSpan> spans = ExamMatcher.freeSpans(List.of(
                period(1, "방학", "2026-02-01", "2026-02-28"),
                period(2, "방학", "2026-02-10", "2026-02-12")), day("2026-01-05"));
        assertEquals(List.of(new FreeSpan(day("2026-02-01"), day("2026-02-28"), List.of("방학"))), spans);
    }

    @Test
    void 지난_기간은_빼고_진행_중인_기간은_넣은_날짜_그대로_둔다() {
        List<FreeSpan> spans = ExamMatcher.freeSpans(List.of(
                period(1, "지난 휴가", "2026-01-01", "2026-01-04"),
                period(2, "지금 방학", "2026-01-01", "2026-01-31")), day("2026-01-05"));
        assertEquals(List.of(new FreeSpan(day("2026-01-01"), day("2026-01-31"), List.of("지금 방학"))), spans);
    }

    // ── 순서 ────────────────────────────────────────

    @Test
    void 결과는_접수가_급한_순서이고_같으면_시험이_빠른_순서() {
        // 오늘 3.25: 1회 실기(접수 3.23–4.13 중)가 2회 필기(접수 4.20 예정)보다 앞
        List<Match> matches = ExamMatcher.match(List.of(sample(INFO_ENGINEER, "schedule-2026-T-1320.json", "T")),
                List.of(period(1, "봄", "2026-04-01", "2026-06-30")), day("2026-03-25"));
        assertEquals(List.of("1회 실기", "2회 필기"),
                matches.stream().map(m -> m.stage().round() + "회 " + m.stage().name()).toList());
        assertEquals(Kind.MAYBE_OPEN, matches.get(0).registration().kind());
        assertEquals(Kind.UPCOMING, matches.get(1).registration().kind());
    }

    private static Optional<Overlap> overlap(String examStart, String examEnd, String freeStart, String freeEnd, String today) {
        List<FreeSpan> spans = ExamMatcher.freeSpans(List.of(period(1, "기간", freeStart, freeEnd)), day(today));
        return ExamMatcher.overlap(range(examStart, examEnd), spans, day(today));
    }

    private static StoredSchedules.CertSchedule sample(Cert cert, String file, String qualgbCd) {
        List<ExamStage> stages = ExamStages.from(Samples.rows(file), qualgbCd);
        FetchState fetch = new FetchState(cert.jmCd(), 2026, FETCHED, stages.size(), FETCHED, null);
        return new StoredSchedules.CertSchedule(cert, List.of(new StoredSchedules.Year(2026, fetch, stages, false)));
    }

    private static FreePeriod period(long id, String name, String start, String end) {
        return new FreePeriod(id, name, day(start), day(end));
    }

    private static DateRange range(String start, String end) {
        return new DateRange(day(start), day(end));
    }

    private static LocalDate day(String text) {
        return LocalDate.parse(text);
    }
}
