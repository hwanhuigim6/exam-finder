package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.Samples;
import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.ExamMatcher;
import com.examfinder.service.ExamMatcher.Match;
import com.examfinder.service.ExamStages;
import com.examfinder.service.RegistrationStatus.Kind;
import com.examfinder.service.RegistrationStatus.Result;
import com.examfinder.service.StoredSchedules;

/** 첫 화면 결과 카드의 글자 (PLAN.md 4장 "첫 화면의 결과 카드"). 예 2·3은 4단계 설계의 손 계산과 같은 화면 글자인지 본다. */
class MatchViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    private static final LocalDateTime FETCHED = LocalDateTime.of(2026, 1, 2, 9, 0);

    // ── 손으로 계산한 예의 화면 글자 ─────────────────

    @Test
    void 예2_카드는_일부_겹침_28일과_접수_예정_7일_뒤() {
        Match m = onlyMatch(new Cert("1320", "정보처리기사", "T", "기사", "정보통신", "정보기술"), "schedule-2026-T-1320.json", "T",
                List.of(period(1, "겨울방학", "2026-02-01", "2026-02-28")), day("2026-01-05"));
        MatchView view = MatchView.of(m, day("2026-01-05"));

        assertEquals("2026년 1회 필기", view.title());
        assertEquals("upcoming", view.status());
        assertEquals("접수 예정 · 7일 뒤 시작", view.statusText());
        assertEquals("partial", view.overlap());
        assertEquals("일부 겹침", view.overlapLabel());
        assertEquals(List.of("겨울방학 2.1 (일) – 2.28 (토) → 2.1 (일) – 2.28 (토), 28일"), view.overlapTexts());
        assertEquals(List.of(MatchView.SPREAD_NOTE), view.notes());
    }

    @Test
    void 예3_카드는_합친_기간_이름_둘과_접수_중일_수_있음_10월_2일_마감() {
        List<Match> matches = ExamMatcher.match(
                List.of(sample(new Cert("9630", "공인중개사", "S", "전문자격", null, null), "schedule-2026-S-9630.json", "S")),
                List.of(period(1, "휴가 앞", "2026-10-28", "2026-10-30"), period(2, "휴가 뒤", "2026-10-31", "2026-11-02")),
                day("2026-09-15"));
        MatchView view = MatchView.of(matches.get(0), day("2026-09-15"));

        assertEquals("maybe-open", view.status());
        assertEquals("접수 중일 수 있음 · 10.2 (금) 마감", view.statusText());
        assertEquals("full", view.overlap());
        assertEquals("내내 비어 있음", view.overlapLabel());
        assertEquals(List.of("휴가 앞, 휴가 뒤 10.28 (수) – 11.2 (월) → 10.31 (토), 1일"), view.overlapTexts());
        assertEquals(List.of(), view.notes(), "하루에 보는 필기는 며칠에 보는지 안내할 것이 없다");
    }

    // ── 접수 상태 글자의 경계 ────────────────────────

    @Test
    void 접수_중_마감이_오늘이면_오늘_마감() {
        assertEquals("접수 중 · 오늘 마감", MatchView.statusText(new Result(Kind.OPEN, TODAY), 2026, TODAY));
    }

    @Test
    void 접수_중_마감이_내일이면_1일_남음() {
        assertEquals("접수 중 · 마감 1일 남음", MatchView.statusText(new Result(Kind.OPEN, day("2026-12-07")), 2026, TODAY));
    }

    @Test
    void 접수_중인데_마감일을_모르면_미정() {
        assertEquals("접수 중 · 마감일 미정", MatchView.statusText(new Result(Kind.OPEN, null), 2026, TODAY));
    }

    @Test
    void 접수_예정이_내일이면_내일_시작_모레면_2일_뒤() {
        assertEquals("접수 예정 · 내일 시작", MatchView.statusText(new Result(Kind.UPCOMING, day("2026-12-07")), 2026, TODAY));
        assertEquals("접수 예정 · 2일 뒤 시작", MatchView.statusText(new Result(Kind.UPCOMING, day("2026-12-08")), 2026, TODAY));
    }

    @Test
    void 합친_접수_기간의_마감이_시험과_다른_해면_연도를_붙인다() {
        // 2027년 시험의 접수가 2026년 12월에 끝나는 경우
        assertEquals("접수 중일 수 있음 · 2026.12.20 (일) 마감",
                MatchView.statusText(new Result(Kind.MAYBE_OPEN, day("2026-12-20")), 2027, TODAY));
    }

    @Test
    void 접수일을_모르거나_끝났으면_날짜_없이() {
        assertEquals("접수일 미정", MatchView.statusText(new Result(Kind.UNKNOWN, null), 2026, TODAY));
        assertEquals("접수 끝", MatchView.statusText(new Result(Kind.CLOSED, null), 2026, TODAY));
        assertEquals("closed", MatchView.status(Kind.CLOSED));
    }

    // ── 카드 아래 안내 ───────────────────────────────

    @Test
    void 실기는_하루만_시행된다고_알린다() {
        assertEquals(List.of(MatchView.PRACTICAL_NOTE), MatchView.notes(stage(1, true, "2026-04-18", "2026-05-06")));
    }

    @Test
    void 필기_없는_0회_실기는_응시_자격도_알린다() {
        assertEquals(List.of(MatchView.NO_WRITTEN_NOTE, MatchView.PRACTICAL_NOTE),
                MatchView.notes(stage(0, true, "2026-04-18", "2026-05-06")));
    }

    @Test
    void 하루짜리_필기는_안내가_없고_여러_날이면_접수할_때_정해진다고_알린다() {
        assertEquals(List.of(), MatchView.notes(stage(1, false, "2026-03-07", "2026-03-07")));
        assertEquals(List.of(MatchView.SPREAD_NOTE), MatchView.notes(stage(1, false, "2026-03-07", "2026-03-20")));
    }

    private static Match onlyMatch(Cert cert, String file, String qualgbCd, List<FreePeriod> periods, LocalDate today) {
        List<Match> matches = ExamMatcher.match(List.of(sample(cert, file, qualgbCd)), periods, today);
        assertEquals(1, matches.size());
        return matches.get(0);
    }

    private static StoredSchedules.CertSchedule sample(Cert cert, String file, String qualgbCd) {
        List<ExamStage> stages = ExamStages.from(Samples.rows(file), qualgbCd);
        FetchState fetch = new FetchState(cert.jmCd(), 2026, FETCHED, stages.size(), FETCHED, null);
        return new StoredSchedules.CertSchedule(cert, List.of(new StoredSchedules.Year(2026, fetch, stages, false)));
    }

    private static ExamStage stage(int round, boolean practical, String examStart, String examEnd) {
        return new ExamStage(2026, round, practical ? "실기" : "필기", practical, List.of(), false,
                new DateRange(day(examStart), day(examEnd)), null);
    }

    private static FreePeriod period(long id, String name, String start, String end) {
        return new FreePeriod(id, name, day(start), day(end));
    }

    private static LocalDate day(String text) {
        return LocalDate.parse(text);
    }
}
