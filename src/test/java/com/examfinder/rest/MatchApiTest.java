package com.examfinder.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.Samples;
import com.examfinder.model.Cert;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.ExamMatcher;
import com.examfinder.service.ExamStages;
import com.examfinder.service.MatchService;
import com.examfinder.service.StoredSchedules;
import com.fasterxml.jackson.databind.JsonNode;

/** GET /api/matches 응답 모양 (PLAN.md 8장). 예 2의 결과를 JSON으로 바꿔 본다. */
class MatchApiTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 5);
    private static final LocalDateTime FETCHED = LocalDateTime.of(2026, 1, 2, 9, 0);

    @Test
    void 예2를_JSON으로() {
        Cert cert = new Cert("1320", "정보처리기사", "T", "기사", "정보통신", "정보기술");
        List<ExamStage> stages = ExamStages.from(Samples.rows("schedule-2026-T-1320.json"), "T");
        FetchState fetch = new FetchState("1320", 2026, FETCHED, stages.size(), FETCHED, null);
        List<StoredSchedules.CertSchedule> schedules = List.of(new StoredSchedules.CertSchedule(cert,
                List.of(new StoredSchedules.Year(2026, fetch, stages, false))));
        List<FreePeriod> periods = List.of(new FreePeriod(1, "겨울방학", LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)));
        // 합친 기간(spans)은 응답에 쓰지 않으므로 비워 둔다
        MatchService.Result result = new MatchService.Result(TODAY, List.of(cert), periods, List.of(), schedules,
                ExamMatcher.match(schedules, periods, TODAY));

        JsonNode body = MatchApi.toJson(result, true);

        assertEquals("2026-01-05", body.get("today").asText());
        assertEquals(1, body.get("items").size());
        JsonNode item = body.get("items").get(0);
        assertEquals("1320", item.get("jmCd").asText());
        assertEquals("정보처리기사", item.get("certName").asText());
        assertEquals(2026, item.get("year").asInt());
        assertEquals(1, item.get("round").asInt());
        assertEquals("필기", item.get("stage").asText());
        assertFalse(item.get("practical").asBoolean());
        assertEquals("2026-01-30", item.get("examStart").asText());
        assertEquals("2026-03-03", item.get("examEnd").asText());

        JsonNode overlap = item.get("overlap");
        assertEquals("PARTIAL", overlap.get("type").asText());
        assertEquals(28, overlap.get("days").asInt());
        JsonNode part = overlap.get("parts").get(0);
        assertEquals("2026-02-01", part.get("start").asText());
        assertEquals("2026-02-28", part.get("end").asText());
        assertEquals("겨울방학", part.get("periods").get(0).asText());

        JsonNode registration = item.get("registration");
        assertEquals("UPCOMING", registration.get("status").asText());
        assertEquals("2026-01-12", registration.get("date").asText());
        assertEquals(2, registration.get("ranges").size(), "정기 접수와 추가 접수");
        assertEquals("2026-01-12", registration.get("ranges").get(0).get("start").asText());
        assertEquals("2026-01-02T09:00", item.get("fetchedAt").asText());

        JsonNode schedule = body.get("schedules").get(0);
        assertEquals("1320", schedule.get("jmCd").asText());
        assertEquals(2026, schedule.get("year").asInt());
        assertEquals("ok", schedule.get("state").asText());
    }
}
