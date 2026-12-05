package com.examfinder.model;

import java.time.LocalDate;

/** 방문자가 넣은 비는 기간 하나. 시작일과 종료일을 모두 포함한다. */
public record FreePeriod(long id, String name, LocalDate startDate, LocalDate endDate) {
}
