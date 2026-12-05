package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.examfinder.model.WatchState;

class ScheduleWatcherTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 12, 0);

    @Test
    void 처음이면_확인한다() {
        assertTrue(ScheduleWatcher.needsCheck(null, NOW));
    }

    @Test
    void 성공한_지_24시간_안이면_건너뛰고_지나면_확인한다() {
        // 서버를 여러 번 다시 켜도 하루 1번만 부르는 근거
        assertFalse(ScheduleWatcher.needsCheck(succeeded(NOW.minusHours(23).minusMinutes(59), 6), NOW));
        assertTrue(ScheduleWatcher.needsCheck(succeeded(NOW.minusHours(24), 6), NOW));
    }

    @Test
    void 한_번도_성공하지_못했으면_실패한_지_50분_뒤에_다시_확인한다() {
        WatchState neverOk = new WatchState("T", 2026, null, null, NOW.minusMinutes(49), "UNAVAILABLE");
        assertFalse(ScheduleWatcher.needsCheck(neverOk, NOW));
        WatchState neverOkLater = new WatchState("T", 2026, null, null, NOW.minusMinutes(50), "UNAVAILABLE");
        assertTrue(ScheduleWatcher.needsCheck(neverOkLater, NOW));
    }

    @Test
    void 성공한_지_24시간이_지나고_방금_실패했으면_기다린다() {
        WatchState okThenFailed = new WatchState("T", 2026, 120, NOW.minusDays(2), NOW.minusMinutes(10), "QUOTA_EXCEEDED");
        assertFalse(ScheduleWatcher.needsCheck(okThenFailed, NOW));
        WatchState okThenFailedLongAgo = new WatchState("T", 2026, 120, NOW.minusDays(2), NOW.minusHours(1), "QUOTA_EXCEEDED");
        assertTrue(ScheduleWatcher.needsCheck(okThenFailedLongAgo, NOW));
    }

    @Test
    void 저장된_건수가_없으면_바뀐_것으로_본다() {
        assertTrue(ScheduleWatcher.changed(null, 0));
        assertTrue(ScheduleWatcher.changed(new WatchState("S", 2027, null, null, NOW, "UNAVAILABLE"), 0));
    }

    @Test
    void 건수가_같으면_그대로이고_다르면_바뀐_것이다() {
        assertFalse(ScheduleWatcher.changed(succeeded(NOW, 120), 120));
        assertTrue(ScheduleWatcher.changed(succeeded(NOW, 120), 121));
        // 줄어든 것도 바뀐 것이다 (취소된 회차)
        assertTrue(ScheduleWatcher.changed(succeeded(NOW, 120), 119));
    }

    private static WatchState succeeded(LocalDateTime at, int count) {
        return new WatchState("T", 2026, count, at, at, null);
    }
}
