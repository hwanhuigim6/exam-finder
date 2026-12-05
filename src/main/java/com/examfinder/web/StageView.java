package com.examfinder.web;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;

/**
 * 시험 단계 하나를 화면 글자로 바꾼 것. JSP에서는 계산하지 않고 이 값만 꺼내 쓴다.
 *
 * @param title 예: "1회 필기", "37회 1차"
 * @param ended 시험 기간이 이미 끝났나. 화면에서 흐리게 보여 준다
 * @param registrationTexts 원서접수 기간들. 추가접수가 있으면 둘 이상. 없으면 "날짜 미정" 하나
 * @param registrationNote 원서접수 아래 작은 글씨. 없으면 null
 * @param examText 예: "2.7 (토) – 3.4 (수)"
 * @param announceText 예: "3.11 (수)"
 * @param announceNote 발표일 아래 작은 글씨. 없으면 null
 */
public record StageView(String title, boolean practical, boolean ended, List<String> registrationTexts,
        String registrationNote, String examText, String announceText, String announceNote) {

    static final String UNDECIDED = "날짜 미정";

    // 큐넷과 비교한 결과 공공데이터포털 자료가 다른 두 곳 [확인: PLAN.md 7.1의 8, 9번]. 날짜는 고칠 수 없으므로 알린다.
    // 모든 종목을 비교하지는 않았으므로 "~일 수 있음"으로 쓴다.
    static final String MERGED_REGISTRATION_NOTE = "빈자리 추가접수까지 합친 기간일 수 있음";
    static final String PRACTICAL_ANNOUNCE_NOTE = "종목에 따라 더 늦을 수 있음";

    // 연도는 화면의 "2026년" 제목에 있으므로 날짜에는 쓰지 않는다. 다른 해의 날짜일 때만 붙인다.
    private static final DateTimeFormatter SAME_YEAR = DateTimeFormatter.ofPattern("M.d (E)", Locale.KOREAN);
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("yyyy.M.d (E)", Locale.KOREAN);

    /** @param today 시험이 끝났는지 정할 때 쓴다 (한국 시간) */
    public static StageView of(ExamStage s, LocalDate today) {
        List<String> registrations = s.registrations().isEmpty()
                ? List.of(UNDECIDED)
                : s.registrations().stream().map(r -> rangeText(r, s.year())).toList();
        String registrationNote = s.registrationMerged() && !s.registrations().isEmpty() ? MERGED_REGISTRATION_NOTE : null;
        String announceNote = s.practical() && s.announce() != null ? PRACTICAL_ANNOUNCE_NOTE : null;
        return new StageView(s.round() + "회 " + s.name(), s.practical(), ended(s.exam(), today), registrations,
                registrationNote, rangeText(s.exam(), s.year()), dateText(s.announce(), s.year()), announceNote);
    }

    /**
     * 시험 기간의 마지막 날이 오늘보다 앞이면 끝난 시험이다.
     * 끝 날짜를 모르면 아직 시험 중일 수 있으므로 끝났다고 하지 않는다.
     */
    static boolean ended(DateRange exam, LocalDate today) {
        return exam != null && exam.end() != null && exam.end().isBefore(today);
    }

    /** 하루면 날짜 하나, 끝 날짜를 모르면 "시작일 – 미정". */
    static String rangeText(DateRange range, int year) {
        if (range == null || range.start() == null) {
            return UNDECIDED;
        }
        if (range.end() == null) {
            return dateText(range.start(), year) + " – 미정";
        }
        if (range.start().equals(range.end())) {
            return dateText(range.start(), year);
        }
        return dateText(range.start(), year) + " – " + dateText(range.end(), year);
    }

    static String dateText(LocalDate date, int year) {
        if (date == null) {
            return UNDECIDED;
        }
        return (date.getYear() == year ? SAME_YEAR : OTHER_YEAR).format(date);
    }
}
