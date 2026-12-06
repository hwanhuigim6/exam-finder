package com.examfinder.service;

import java.time.Duration;
import java.time.LocalDateTime;

import com.examfinder.model.FetchState;

/**
 * 외부 API를 지금 부를지 정한다 (PLAN.md 6.3 "R4에서 외부 API를 부르는 조건"). DB와 네트워크 없이 시험할 수 있다.
 */
public final class FetchPolicy {

    /** 누가 받으려 하는가. */
    public enum Mode {
        /** 담기 직후 등 보통의 요청: 24시간 안에 받았으면 그대로 쓰고, 실패 직후 10분은 기다린다 */
        NORMAL,
        /**
         * 사용자가 [다시 시도]를 누름: 언제 받았든 새로 받는다.
         * 호출 한도를 아끼는 것보다 정확한 정보가 먼저라서 24시간 규칙도 따르지 않는다 (PLAN.md 12장 결정 5).
         */
        RETRY,
        /** 하루 1번 새 일정 확인이 건수가 바뀐 것을 봄: 언제 받았든 새로 받는다 (PLAN.md 6.5) */
        WATCHER,
        /**
         * 서버가 모든 자격증의 일정을 나눠 받음 (PLAN.md 12장 결정 8): 언제나 받는다.
         * 받을 것을 고를 때(ScheduleDao.fillTargets) 받은 지 24시간이 지났는지 이미 따졌다.
         */
        FILLER
    }

    public enum Decision {
        /** 외부 API를 부른다 */
        FETCH,
        /** 24시간 안에 받은 것이 있어 그대로 쓴다 */
        FRESH,
        /** 조금 전에 실패해서 아직 다시 부르지 않는다 */
        WAIT_AFTER_FAILURE
    }

    /** 일정은 하루에 여러 번 바뀌지 않는다고 보고 24시간 동안 다시 받지 않는다 [가정]. 호출 한도(하루 1,000번)도 아낀다. */
    static final Duration FRESH_FOR = Duration.ofHours(24);

    /** 외부 API가 멈췄을 때 화면을 열 때마다 부르지 않게 10분 기다린다 [가정]. */
    static final Duration WAIT_AFTER_FAILURE = Duration.ofMinutes(10);

    private FetchPolicy() {
    }

    /** @param state 받은 기록. 한 번도 시도하지 않았으면 null */
    public static Decision decide(FetchState state, LocalDateTime now, Mode mode) {
        if (mode != Mode.NORMAL || state == null) {
            return Decision.FETCH;
        }
        if (state.everSucceeded() && now.isBefore(state.succeededAt().plus(FRESH_FOR))) {
            return Decision.FRESH;
        }
        if (state.lastAttemptFailed()
                && now.isBefore(state.lastAttemptAt().plus(WAIT_AFTER_FAILURE))) {
            return Decision.WAIT_AFTER_FAILURE;
        }
        return Decision.FETCH;
    }
}
