package com.examfinder.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.examfinder.model.DateRange;
import com.examfinder.service.ExamFinder;
import com.examfinder.service.ExamMatcher.Match;
import com.examfinder.service.ExamMatcher.OverlapType;
import com.examfinder.service.PeriodRules;
import com.examfinder.service.ScheduleFiller;

/**
 * 시험 찾기에서 비는 기간을 골랐을 때의 화면 글자 (PLAN.md 12장 결정 6). JSP에서는 계산하지 않고 이 값만 꺼내 쓴다.
 *
 * @param from 고른 기간의 시작일 (yyyy-MM-dd). 주소와 입력칸에 쓴다
 * @param to 고른 기간의 종료일 (yyyy-MM-dd)
 * @param rangeText 예: "2026년 12월 21일 (월) – 2027년 2월 28일 (일)"
 * @param daysText 예: "70일"
 * @param savedName [담기]로 이 기간을 함께 저장할 때의 이름. 예: "비는 기간 12.21–2.28"
 * @param lines 자격증(종목코드)마다 겹치는 시험 줄. 접수가 끝나지 않은 것만, 접수가 급한 순서
 * @param closed 접수가 끝난 겹치는 시험. 화면에서 접어 둔다
 * @param notices 결과에서 빠졌을 수 있는 까닭 (받지 못한 일정, 공고 전인 해, 받지 않는 해)
 * @param basisText 예: "12월 6일 11:00–13:05에 받은 일정으로 찾았습니다". 받은 일정이 없으면 null
 */
public record FinderView(String from, String to, String rangeText, String daysText, String savedName,
        Map<String, List<ExamLine>> lines, List<ClosedLine> closed, List<String> notices, String basisText) {

    /**
     * 자격증 줄 아래의 시험 한 줄.
     *
     * @param title 예: "2027년 1회 필기"
     * @param examText 예: "1.10 (일) – 1.14 (목)"
     * @param overlap full, partial (CSS 이름에 쓴다)
     * @param overlapText "내내 비어 있음" 또는 "일부 겹침 · 3일"
     * @param status open, maybe-open, upcoming, unknown (MatchView와 같다. CSS 이름에 쓴다)
     * @param statusText 예: "접수 예정 · 23일 뒤 시작"
     */
    public record ExamLine(String title, String examText, String overlap, String overlapText, String status,
            String statusText) {
    }

    /** 접수가 끝난 시험 한 줄. */
    public record ClosedLine(String jmCd, String certName, String title, String examText, String overlapText) {
    }

    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("M.d", Locale.KOREAN);
    private static final DateTimeFormatter SAME_YEAR_TIME = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN);
    private static final DateTimeFormatter OTHER_YEAR_TIME = DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm",
            Locale.KOREAN);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN);

    /** @param keyConfigured 이 서버에 인증키가 있나. 없으면 받지 못한 일정을 새로 받지 않는다고 알린다 */
    public static FinderView of(ExamFinder.Result r, LocalDate today, boolean keyConfigured) {
        DateRange p = r.period();
        Map<String, List<ExamLine>> lines = new LinkedHashMap<>();
        for (ExamFinder.Hit hit : r.hits()) {
            lines.put(hit.cert().jmCd(), hit.matches().stream().map(m -> line(m, today)).toList());
        }
        List<ClosedLine> closed = r.closed().stream().map(m -> closedLine(m, today)).toList();
        return new FinderView(p.start().toString(), p.end().toString(), PeriodView.rangeText(p.start(), p.end()),
                PeriodRules.days(p.start(), p.end()) + "일", savedName(p), lines, closed,
                notices(r, today, keyConfigured), basisText(r.oldestFetch(), r.newestFetch(), today));
    }

    static ExamLine line(Match m, LocalDate today) {
        MatchView v = MatchView.of(m, today);
        return new ExamLine(v.title(), v.stage().examText(), v.overlap(), overlapText(m), v.status(), v.statusText());
    }

    static ClosedLine closedLine(Match m, LocalDate today) {
        MatchView v = MatchView.of(m, today);
        return new ClosedLine(m.cert().jmCd(), m.cert().name(), v.title(), v.stage().examText(), overlapText(m));
    }

    static String overlapText(Match m) {
        return m.overlap().type() == OverlapType.FULL ? "내내 비어 있음" : "일부 겹침 · " + m.overlap().days() + "일";
    }

    /** 예: "비는 기간 12.21–2.28". 비는 기간 화면에서 이름을 고칠 수 있다. */
    static String savedName(DateRange p) {
        return "비는 기간 " + SHORT_DATE.format(p.start()) + "–" + SHORT_DATE.format(p.end());
    }

    /**
     * 결과에 없다고 "그 기간에 시험이 없다"로 읽히지 않게, 빠졌을 수 있는 까닭을 알린다.
     * 올해는 거의 모든 자격증의 일정이 나와 있으므로, 공고 전 안내는 내년부터만 한다.
     */
    static List<String> notices(ExamFinder.Result r, LocalDate today, boolean keyConfigured) {
        List<String> notices = new ArrayList<>();
        if (r.missingCerts() > 0) {
            notices.add(keyConfigured
                    ? r.missingCerts() + "개 종목은 일정을 아직 받는 중이라 결과에서 빠져 있을 수 있습니다. 서버가 1시간마다 "
                            + ScheduleFiller.PER_RUN + "개씩, 하루 " + ScheduleFiller.DAILY_BUDGET + "개까지 받고 있습니다."
                    : r.missingCerts() + "개 종목은 저장된 일정이 없어 결과에서 빠져 있을 수 있습니다. 이 서버에는 인증키가 없어 새로 받지 않습니다.");
        }
        for (ExamFinder.YearCoverage c : r.coverage()) {
            if (c.year() > today.getYear() && c.announced() < c.total()) {
                notices.add(c.year() + "년 일정이 나온 자격증은 " + c.total() + "개 중 " + c.announced() + "개뿐입니다. 나머지 자격증의 "
                        + c.year() + "년 시험은 일정이 공고되어야 찾을 수 있습니다.");
            }
        }
        for (int year : r.unsupportedYears()) {
            notices.add(year + "년 시험은 찾지 않았습니다. 일정은 올해와 내년 것만 받습니다.");
        }
        return notices;
    }

    /** 결과의 기준 시각: 견준 일정을 언제 받았나. 같은 날이면 날짜를 한 번만 쓴다. */
    static String basisText(LocalDateTime oldest, LocalDateTime newest, LocalDate today) {
        if (oldest == null) {
            return null;
        }
        String first = (oldest.getYear() == today.getYear() ? SAME_YEAR_TIME : OTHER_YEAR_TIME).format(oldest);
        String range;
        if (oldest.equals(newest)) {
            range = first;
        } else if (oldest.toLocalDate().equals(newest.toLocalDate())) {
            range = first + "–" + TIME.format(newest);
        } else {
            range = first + " – " + (newest.getYear() == today.getYear() ? SAME_YEAR_TIME : OTHER_YEAR_TIME).format(newest);
        }
        return range + "에 받은 일정으로 찾았습니다";
    }
}
