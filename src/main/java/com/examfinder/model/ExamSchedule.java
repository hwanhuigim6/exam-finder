package com.examfinder.model;

import java.time.LocalDate;

/**
 * 시험일정 API의 한 행 (PLAN.md 7.1). 받은 그대로 저장하고, 시험 단계로 나누는 일은 ExamStages가 한다.
 * 날짜가 빈 칸("")으로 온 것은 null이다.
 *
 * @param implSeq 회차. 전문자격은 "37회"의 37
 * @param description 예: "국가기술자격 기사 (2026년도 제1회)", "전문자격 (2026년도 37회 2차)"
 */
public record ExamSchedule(
        int implYear,
        int implSeq,
        String description,
        LocalDate docRegStart,
        LocalDate docRegEnd,
        LocalDate docExamStart,
        LocalDate docExamEnd,
        LocalDate docPass,
        LocalDate pracRegStart,
        LocalDate pracRegEnd,
        LocalDate pracExamStart,
        LocalDate pracExamEnd,
        LocalDate pracPass) {

    /** 필기 칸(접수, 시험, 발표)에 날짜가 하나라도 있는가. */
    public boolean hasWrittenDates() {
        return docRegStart != null || docRegEnd != null || docExamStart != null || docExamEnd != null || docPass != null;
    }

    /** 실기 칸에 날짜가 하나라도 있는가. 전문자격은 항상 비어 있다. */
    public boolean hasPracticalDates() {
        return pracRegStart != null || pracRegEnd != null || pracExamStart != null || pracExamEnd != null
                || pracPass != null;
    }
}
