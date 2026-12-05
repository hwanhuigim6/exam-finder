package com.examfinder.model;

import java.time.LocalDateTime;

/**
 * exam_fetch 한 행: 한 자격증의 한 해 일정을 언제 받았나 (PLAN.md 5장).
 *
 * @param succeededAt 마지막으로 받기에 성공한 때. 한 번도 성공하지 못했으면 null
 * @param rowCount 그때 받은 행 수. 0이면 정상이지만 아직 공고 전
 * @param lastError 마지막 시도가 실패했으면 그 종류(ExternalApiException.Kind의 이름), 성공했으면 null
 */
public record FetchState(String jmCd, int implYear, LocalDateTime succeededAt, int rowCount,
        LocalDateTime lastAttemptAt, String lastError) {

    public boolean everSucceeded() {
        return succeededAt != null;
    }

    public boolean lastAttemptFailed() {
        return lastError != null;
    }
}
