package com.examfinder.model;

import java.time.LocalDate;

/** 날짜 구간 (시작일과 종료일 모두 포함). API가 한쪽을 빈 칸으로 줄 수 있어서 둘 다 null일 수 있다. */
public record DateRange(LocalDate start, LocalDate end) {

    public boolean isEmpty() {
        return start == null && end == null;
    }
}
