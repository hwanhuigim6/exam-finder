package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.examfinder.external.ExternalApiException.Kind;

class ScheduleFillerTest {

    @Test
    void 한_차례에_100개까지_받는다() {
        assertEquals(100, ScheduleFiller.batchSize(0));
        assertEquals(100, ScheduleFiller.batchSize(600));
    }

    @Test
    void 하루_몫_700개에서_남은_만큼만_받는다() {
        assertEquals(50, ScheduleFiller.batchSize(650));
        assertEquals(1, ScheduleFiller.batchSize(699));
        assertEquals(0, ScheduleFiller.batchSize(700));
    }

    @Test
    void 사람들이_많이_불러_몫을_넘었으면_받지_않는다() {
        // 오늘 부른 수에는 담기와 [다시 시도]도 들어간다
        assertEquals(0, ScheduleFiller.batchSize(950));
    }

    @Test
    void 한도_초과와_인증키_문제는_바로_멈춘다() {
        assertTrue(ScheduleFiller.stopsRun(Kind.QUOTA_EXCEEDED, 1));
        assertTrue(ScheduleFiller.stopsRun(Kind.KEY_REJECTED, 1));
    }

    @Test
    void 다른_실패는_3번_잇달아_실패하면_멈춘다() {
        assertFalse(ScheduleFiller.stopsRun(Kind.UNAVAILABLE, 1));
        assertFalse(ScheduleFiller.stopsRun(Kind.BAD_RESPONSE, 2));
        assertTrue(ScheduleFiller.stopsRun(Kind.UNAVAILABLE, 3));
    }
}
