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
 * @param registrationTexts 원서접수 기간들. 추가접수가 있으면 둘 이상. 없으면 "날짜 미정" 하나
 * @param examText 예: "2.7 (토) – 3.4 (수)"
 * @param announceText 예: "3.11 (수)"
 */
public record StageView(String title, boolean practical, List<String> registrationTexts, String examText,
        String announceText) {

    static final String UNDECIDED = "날짜 미정";

    // 연도는 화면의 "2026년" 제목에 있으므로 날짜에는 쓰지 않는다. 다른 해의 날짜일 때만 붙인다.
    private static final DateTimeFormatter SAME_YEAR = DateTimeFormatter.ofPattern("M.d (E)", Locale.KOREAN);
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("yyyy.M.d (E)", Locale.KOREAN);

    public static StageView of(ExamStage s) {
        List<String> registrations = s.registrations().isEmpty()
                ? List.of(UNDECIDED)
                : s.registrations().stream().map(r -> rangeText(r, s.year())).toList();
        return new StageView(s.round() + "회 " + s.name(), s.practical(), registrations,
                rangeText(s.exam(), s.year()), dateText(s.announce(), s.year()));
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
