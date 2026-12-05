package com.examfinder.web;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.service.ExamMatcher.Match;
import com.examfinder.service.ExamMatcher.OverlapType;
import com.examfinder.service.ExamMatcher.Part;
import com.examfinder.service.RegistrationStatus;

/**
 * 첫 화면의 결과 카드 한 장을 화면 글자로 바꾼 것 (PLAN.md 4장 "첫 화면의 결과 카드"). JSP에서는 계산하지 않는다.
 *
 * @param title 예: "2026년 40회 필기"
 * @param status open, maybe-open, upcoming, unknown, closed (CSS 이름에 쓴다)
 * @param statusText 예: "접수 예정 · 2일 뒤 시작", "접수 중일 수 있음 · 10.2 (금) 마감"
 * @param overlap full, partial (CSS 이름에 쓴다)
 * @param overlapLabel "내내 비어 있음" 또는 "일부 겹침"
 * @param overlapTexts 겹치는 부분마다 한 줄. 예: "겨울방학 2.1 (일) – 2.28 (토) → 2.12 (목) – 2.28 (토), 17일"
 * @param stage 시험 기간과 원서접수 글자, 합친 접수 기간 안내 (자격증 일정표와 같은 글자)
 * @param notes 카드 아래 작은 안내
 */
public record MatchView(String jmCd, String certName, String title, String status, String statusText, String overlap,
        String overlapLabel, List<String> overlapTexts, StageView stage, List<String> notes) {

    static final String SPREAD_NOTE = "시험 기간 중 며칠에 보는지는 원서를 접수할 때 정해집니다.";
    static final String PRACTICAL_NOTE = "실기는 종목에 따라 이 기간 중 하루만 시행됩니다. 큐넷에서 시험일을 확인하세요.";
    static final String NO_WRITTEN_NOTE = "필기 없이 실기만 있는 회차입니다. 응시 자격은 큐넷에서 확인하세요.";

    public static MatchView of(Match m, LocalDate today) {
        ExamStage s = m.stage();
        StageView stage = StageView.of(s, today);
        boolean full = m.overlap().type() == OverlapType.FULL;
        return new MatchView(m.cert().jmCd(), m.cert().name(), s.year() + "년 " + stage.title(),
                status(m.registration().kind()), statusText(m.registration(), s.year(), today),
                full ? "full" : "partial", full ? "내내 비어 있음" : "일부 겹침", overlapTexts(m, s.year()), stage,
                notes(s));
    }

    static String status(RegistrationStatus.Kind kind) {
        return switch (kind) {
            case OPEN -> "open";
            case MAYBE_OPEN -> "maybe-open";
            case UPCOMING -> "upcoming";
            case UNKNOWN -> "unknown";
            case CLOSED -> "closed";
        };
    }

    /** @param year 시험 연도. 마감일이 다른 해일 때만 연도를 붙인다 */
    static String statusText(RegistrationStatus.Result r, int year, LocalDate today) {
        return switch (r.kind()) {
            case OPEN -> "접수 중 · " + (r.date() == null ? "마감일 미정" : deadlineText(r.date(), today));
            // 정기 접수가 언제 끝나는지 모르므로 남은 날 수를 세지 않고 API의 마지막 날만 쓴다 (PLAN.md 6.2)
            case MAYBE_OPEN -> "접수 중일 수 있음"
                    + (r.date() == null ? "" : " · " + StageView.dateText(r.date(), year) + " 마감");
            case UPCOMING -> "접수 예정 · " + startText(r.date(), today);
            case UNKNOWN -> "접수일 미정";
            case CLOSED -> "접수 끝";
        };
    }

    private static String deadlineText(LocalDate deadline, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, deadline);
        return days == 0 ? "오늘 마감" : "마감 " + days + "일 남음";
    }

    private static String startText(LocalDate start, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, start);
        return days == 1 ? "내일 시작" : days + "일 뒤 시작";
    }

    static List<String> overlapTexts(Match m, int year) {
        List<String> texts = new ArrayList<>();
        for (Part p : m.overlap().parts()) {
            String span = StageView.rangeText(new DateRange(p.span().start(), p.span().end()), year);
            String part = StageView.rangeText(new DateRange(p.start(), p.end()), year);
            texts.add(String.join(", ", p.span().names()) + " " + span + " → " + part + ", " + p.days() + "일");
        }
        return texts;
    }

    static List<String> notes(ExamStage s) {
        List<String> notes = new ArrayList<>();
        // 0회는 필기 날짜가 모두 비고 실기만 온 회차다 [확인: PLAN.md 7.1의 6번]. ExamStages가 실기 단계만 만든다
        if (s.practical() && s.round() == 0) {
            notes.add(NO_WRITTEN_NOTE);
        }
        if (s.practical()) {
            notes.add(PRACTICAL_NOTE);
        } else if (!s.exam().start().equals(s.exam().end())) {
            notes.add(SPREAD_NOTE);
        }
        return notes;
    }
}
