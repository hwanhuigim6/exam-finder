package com.examfinder.web;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

import com.examfinder.model.FreePeriod;
import com.examfinder.service.PeriodRules;

/**
 * 비는 기간 한 줄을 화면에 보여 줄 글자로 바꾼 것. JSP에서는 계산하지 않고 이 값만 꺼내 쓴다.
 *
 * @param startDate 고치기 입력칸에 처음 넣을 값. JSP에서 그대로 쓰면 yyyy-MM-dd가 된다
 * @param rangeText 예: "2027년 2월 1일 (월) – 2월 28일 (일)"
 * @param daysText 예: "28일"
 * @param stateText 예: "12일 뒤 시작", "지금 비어 있음", "지난 기간"
 * @param state upcoming, ongoing, ended (CSS 이름에 쓴다)
 */
public record PeriodView(long id, String name, LocalDate startDate, LocalDate endDate, String rangeText,
        String daysText, String stateText, String state) {

    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    public static PeriodView of(FreePeriod p, LocalDate today) {
        return new PeriodView(p.id(), p.name(), p.startDate(), p.endDate(), rangeText(p.startDate(), p.endDate()),
                PeriodRules.days(p.startDate(), p.endDate()) + "일",
                stateText(p.startDate(), p.endDate(), today), state(p.startDate(), p.endDate(), today));
    }

    /** 같은 해면 끝 날짜의 연도를 생략하고, 하루짜리면 날짜 하나만 쓴다. */
    static String rangeText(LocalDate start, LocalDate end) {
        if (start.equals(end)) {
            return FULL.format(start);
        }
        DateTimeFormatter endFormat = start.getYear() == end.getYear() ? SHORT : FULL;
        return FULL.format(start) + " – " + endFormat.format(end);
    }

    static String state(LocalDate start, LocalDate end, LocalDate today) {
        if (end.isBefore(today)) {
            return "ended";
        }
        return start.isAfter(today) ? "upcoming" : "ongoing";
    }

    static String stateText(LocalDate start, LocalDate end, LocalDate today) {
        return switch (state(start, end, today)) {
            case "ended" -> "지난 기간";
            case "ongoing" -> "지금 비어 있음";
            default -> {
                long daysLeft = ChronoUnit.DAYS.between(today, start);
                yield daysLeft == 1 ? "내일 시작" : daysLeft + "일 뒤 시작";
            }
        };
    }
}
