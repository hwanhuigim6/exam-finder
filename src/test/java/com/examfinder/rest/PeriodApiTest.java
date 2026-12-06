package com.examfinder.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** /api/periods/{id}의 번호 해석. 번호가 될 수 없는 값은 모두 404(없는 주소)다. */
class PeriodApiTest {

    @Test
    void 숫자면_그_번호다() throws Exception {
        assertEquals(7L, PeriodApi.periodId("7"));
    }

    @Test
    void DB_번호의_최댓값도_읽는다() throws Exception {
        // period_id는 INT UNSIGNED라서 4294967295까지 있다. int로 읽으면 넘친다.
        assertEquals(4_294_967_295L, PeriodApi.periodId("4294967295"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "0", "007", "-1", "abc", "7a", "1.5", " 7", "１２", "12345678901" })
    void 번호가_될_수_없으면_404다(String segment) {
        JsonServlet.HttpProblem e = assertThrows(JsonServlet.HttpProblem.class, () -> PeriodApi.periodId(segment));
        assertEquals(404, e.status());
    }
}
