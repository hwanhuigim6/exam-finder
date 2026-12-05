package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.examfinder.model.FetchState;
import com.examfinder.service.FetchPolicy.Decision;
import com.examfinder.service.FetchPolicy.Mode;

class FetchPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 12, 0);

    @Test
    void 한_번도_받지_않았으면_부른다() {
        assertEquals(Decision.FETCH, FetchPolicy.decide(null, NOW, Mode.NORMAL));
    }

    @Test
    void 성공한_지_24시간_안이면_그대로_쓰고_지나면_다시_부른다() {
        assertEquals(Decision.FRESH, FetchPolicy.decide(succeeded(NOW.minusHours(23).minusMinutes(59)), NOW, Mode.NORMAL));
        assertEquals(Decision.FETCH, FetchPolicy.decide(succeeded(NOW.minusHours(24)), NOW, Mode.NORMAL));
    }

    @Test
    void 공고_전_0건도_24시간_동안은_다시_부르지_않는다() {
        FetchState zero = new FetchState("1320", 2027, NOW.minusHours(1), 0, NOW.minusHours(1), null);
        assertEquals(Decision.FRESH, FetchPolicy.decide(zero, NOW, Mode.NORMAL));
    }

    @Test
    void 실패한_지_10분_안이면_기다리고_지나면_다시_부른다() {
        assertEquals(Decision.WAIT_AFTER_FAILURE, FetchPolicy.decide(failed(NOW.minusMinutes(9)), NOW, Mode.NORMAL));
        assertEquals(Decision.FETCH, FetchPolicy.decide(failed(NOW.minusMinutes(10)), NOW, Mode.NORMAL));
    }

    @Test
    void 다시_시도는_실패_직후에도_부른다() {
        assertEquals(Decision.FETCH, FetchPolicy.decide(failed(NOW.minusMinutes(1)), NOW, Mode.RETRY));
    }

    @Test
    void 다시_시도도_24시간_안에_성공한_것이_있으면_부르지_않는다() {
        // 다시 시도 버튼을 여러 번 눌러 호출 한도를 쓰지 않게 한다
        FetchState okThenFailed = new FetchState("1320", 2026, NOW.minusHours(2), 6, NOW.minusMinutes(1), "UNAVAILABLE");
        assertEquals(Decision.FRESH, FetchPolicy.decide(okThenFailed, NOW, Mode.RETRY));
    }

    @Test
    void 예전_성공이_24시간_지났고_방금_실패했으면_기다린다() {
        FetchState oldOkThenFailed = new FetchState("1320", 2026, NOW.minusDays(2), 6, NOW.minusMinutes(3), "UNAVAILABLE");
        assertEquals(Decision.WAIT_AFTER_FAILURE, FetchPolicy.decide(oldOkThenFailed, NOW, Mode.NORMAL));
    }

    @Test
    void 새_일정_확인은_언제_받았든_부른다() {
        assertEquals(Decision.FETCH, FetchPolicy.decide(succeeded(NOW.minusMinutes(5)), NOW, Mode.WATCHER));
        assertEquals(Decision.FETCH, FetchPolicy.decide(failed(NOW.minusMinutes(1)), NOW, Mode.WATCHER));
    }

    private static FetchState succeeded(LocalDateTime at) {
        return new FetchState("1320", 2026, at, 6, at, null);
    }

    private static FetchState failed(LocalDateTime at) {
        return new FetchState("1320", 2026, null, 0, at, "UNAVAILABLE");
    }
}
