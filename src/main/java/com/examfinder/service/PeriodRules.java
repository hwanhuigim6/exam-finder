package com.examfinder.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

import com.examfinder.model.DateRange;

/**
 * 비는 기간 입력 검사 (PLAN.md 8장 "입력 검증"). DB와 화면 없이 테스트할 수 있다.
 * 화면에서도 같은 검사를 하지만 서버에서 반드시 다시 한다.
 */
public final class PeriodRules {

    /** DB 칸 VARCHAR(30)과 같다. 글자 수는 이모지도 한 글자로 센다. */
    public static final int NAME_MAX = 30;

    /** 한 기간은 최대 1년. 윤년의 1월 1일–12월 31일(366일)까지 넣을 수 있게 366으로 둔다. */
    public static final int MAX_DAYS = 366;

    /** 검사를 통과한 입력. 이름은 앞뒤 공백을 지운 것이다. */
    public record Valid(String name, LocalDate startDate, LocalDate endDate) {
    }

    private PeriodRules() {
    }

    public static Valid check(String rawName, String rawStart, String rawEnd, LocalDate today)
            throws InvalidInputException {
        String name = checkName(rawName);
        DateRange range = checkRange(rawStart, rawEnd, today);
        return new Valid(name, range.start(), range.end());
    }

    /**
     * 시험 찾기의 주소(from, to)처럼 이름 없이 날짜만 받을 때. 둘 다 비었으면 기간을 고르지 않은 것이다.
     *
     * @return 둘 다 비었으면 null
     */
    public static DateRange optionalRange(String rawStart, String rawEnd, LocalDate today)
            throws InvalidInputException {
        if (isBlank(rawStart) && isBlank(rawEnd)) {
            return null;
        }
        return checkRange(rawStart, rawEnd, today);
    }

    /** 기간 추가와 시험 찾기가 같은 날짜 규칙을 쓴다. 이미 시작했어도 끝나는 날이 오늘 이후면 받는다. */
    private static DateRange checkRange(String rawStart, String rawEnd, LocalDate today) throws InvalidInputException {
        LocalDate start = parseDate(rawStart, "시작하는 날");
        LocalDate end = parseDate(rawEnd, "끝나는 날");
        if (end.isBefore(start)) {
            throw new InvalidInputException("INVALID_PERIOD", "끝나는 날이 시작하는 날보다 빠릅니다.");
        }
        if (end.isBefore(today)) {
            throw new InvalidInputException("PERIOD_ENDED", "이미 끝난 기간은 넣을 수 없습니다. 오늘 이후의 날짜를 골라 주세요.");
        }
        if (days(start, end) > MAX_DAYS) {
            throw new InvalidInputException("PERIOD_TOO_LONG", "한 기간은 1년(366일)까지 넣을 수 있습니다. 나누어 넣어 주세요.");
        }
        return new DateRange(start, end);
    }

    private static boolean isBlank(String raw) {
        return raw == null || raw.isBlank();
    }

    /** 시작일과 종료일을 모두 포함한 일수. 같은 날이면 1일. */
    public static long days(LocalDate start, LocalDate end) {
        return ChronoUnit.DAYS.between(start, end) + 1;
    }

    private static String checkName(String rawName) throws InvalidInputException {
        String name = rawName == null ? "" : rawName.strip();
        if (name.isEmpty()) {
            throw new InvalidInputException("NAME_REQUIRED", "기간 이름을 적어 주세요. 예: 겨울방학");
        }
        if (name.codePointCount(0, name.length()) > NAME_MAX) {
            throw new InvalidInputException("NAME_TOO_LONG", "기간 이름은 " + NAME_MAX + "자까지 적을 수 있습니다.");
        }
        return name;
    }

    /**
     * yyyy-MM-dd만 받는다. LocalDate.parse는 없는 날짜(2월 30일)를 고쳐 주지 않고 오류를 낸다 (ResolverStyle.STRICT).
     * 브라우저의 날짜 입력칸이 이 형식으로 보내므로 다른 형식은 받지 않는다.
     */
    private static LocalDate parseDate(String raw, String label) throws InvalidInputException {
        String text = raw == null ? "" : raw.strip();
        if (text.isEmpty()) {
            throw new InvalidInputException("DATE_REQUIRED", label + "을 골라 주세요.");
        }
        if (!text.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new InvalidInputException("INVALID_DATE", label + "의 형식이 맞지 않습니다. 예: 2027-02-01");
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new InvalidInputException("INVALID_DATE", label + "은 달력에 없는 날짜입니다: " + text);
        }
    }
}
