package com.examfinder.web;

import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FreePeriod;

/**
 * 자격증 일정표의 한 줄 일정표: 한 해를 가로 1–12월로 놓고, 시험 단계마다 한 줄에 원서접수·시험(막대)과 발표(점)를 그린다.
 * 내 비는 기간은 배경에 옅게, 오늘은 세로선으로 둔다.
 * 위치와 길이는 그 해 날 수에 대한 %로 여기서 계산하고, JSP는 div의 left·width로만 쓴다 (그림 라이브러리를 쓰지 않음).
 * 화면 읽기 프로그램에는 숨긴다 (aria-hidden). 아래 목록이 같은 내용을 글로 주기 때문이다.
 *
 * @param months 1월부터 12월까지 각 달 1일의 위치
 * @param rows 단계마다 한 줄. 일정표 목록과 같은 순서
 * @param freeBars 내 비는 기간 중 이 해에 걸친 부분
 * @param todayLeft 오늘의 위치. 오늘이 다른 해면 null
 */
public record YearTimeline(List<Month> months, List<Row> rows, List<Bar> freeBars, String todayLeft) {

    /** 단계가 이보다 많으면(매주 시험이 있는 기능사 등) 줄을 얇게 하고 줄 이름을 뺀다. 12는 한 해 열두 달에 맞춘 값 [가정] */
    static final int COMPACT_OVER = 12;

    /** @param left CSS의 left 값 (%) */
    public record Month(int number, String left) {
    }

    /**
     * @param left CSS의 left 값 (%)
     * @param width CSS의 width 값 (%)
     */
    public record Bar(String left, String width) {
    }

    /**
     * @param label 예: "1회 필기"
     * @param ended 시험이 끝난 단계. 흐리게 그린다
     * @param announceLeft 발표일의 위치. 발표일이 없거나 다른 해면 null
     */
    public record Row(String label, boolean ended, List<Bar> registrations, Bar exam, String announceLeft) {
    }

    public static YearTimeline of(int year, List<ExamStage> stages, List<FreePeriod> periods, LocalDate today) {
        List<Month> months = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            months.add(new Month(m, percent(leftOf(LocalDate.of(year, m, 1)))));
        }
        List<Row> rows = stages.stream().map(s -> row(s, today)).toList();
        List<Bar> freeBars = new ArrayList<>();
        for (FreePeriod p : periods) {
            Bar bar = bar(year, p.startDate(), p.endDate());
            if (bar != null) {
                freeBars.add(bar);
            }
        }
        String todayLeft = today.getYear() == year ? percent(leftOf(today)) : null;
        return new YearTimeline(months, rows, freeBars, todayLeft);
    }

    /** 단계가 많아 얇은 줄로 그리는가. */
    public boolean compact() {
        return rows.size() > COMPACT_OVER;
    }

    private static Row row(ExamStage s, LocalDate today) {
        List<Bar> registrations = new ArrayList<>();
        for (DateRange r : s.registrations()) {
            Bar bar = bar(s.year(), r);
            if (bar != null) {
                registrations.add(bar);
            }
        }
        LocalDate announce = s.announce();
        String announceLeft = announce != null && announce.getYear() == s.year() ? percent(leftOf(announce)) : null;
        return new Row(s.round() + "회 " + s.name(), StageView.ended(s.exam(), today), registrations,
                bar(s.year(), s.exam()), announceLeft);
    }

    /** 끝 날짜를 모르면(API가 빈 칸으로 줌) 시작일 하루로 그린다. 시작일을 모르면 그리지 않는다. */
    private static Bar bar(int year, DateRange range) {
        if (range == null || range.start() == null) {
            return null;
        }
        return bar(year, range.start(), range.end() == null ? range.start() : range.end());
    }

    /**
     * start–end(둘 다 포함) 중 이 해에 든 부분. 해를 넘는 기간(12월 말 시작 등)은 해의 끝에서 자른다.
     * 이 해에 하루도 들지 않으면 null.
     */
    static Bar bar(int year, LocalDate start, LocalDate end) {
        LocalDate first = LocalDate.of(year, 1, 1);
        LocalDate last = LocalDate.of(year, 12, 31);
        LocalDate from = start.isBefore(first) ? first : start;
        LocalDate to = end.isAfter(last) ? last : end;
        if (from.isAfter(to)) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return new Bar(percent(leftOf(from)), percent(days * 100.0 / Year.of(year).length()));
    }

    /** 그날이 시작하는 위치. 1월 1일이 0, 12월 31일이 (날 수 - 1) / 날 수. */
    static double leftOf(LocalDate date) {
        return (date.getDayOfYear() - 1) * 100.0 / date.lengthOfYear();
    }

    /** CSS에 그대로 넣을 수 있게 소수점 셋째 자리까지. 나라 설정에 따라 쉼표가 되지 않게 Locale.ROOT를 쓴다. */
    static String percent(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
