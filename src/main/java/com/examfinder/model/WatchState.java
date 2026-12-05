package com.examfinder.model;

import java.time.LocalDateTime;

/**
 * schedule_watch 한 행: 자격구분·연도별 전체 일정 건수를 마지막으로 확인한 기록 (PLAN.md 6.5).
 *
 * @param totalCount 마지막으로 확인한 건수. 한 번도 성공하지 못했으면 null
 * @param checkedAt 마지막으로 확인에 성공한 때. 한 번도 성공하지 못했으면 null
 * @param lastError 마지막 시도가 실패했으면 그 종류, 성공했으면 null
 */
public record WatchState(String qualgbCd, int implYear, Integer totalCount, LocalDateTime checkedAt,
        LocalDateTime lastAttemptAt, String lastError) {
}
