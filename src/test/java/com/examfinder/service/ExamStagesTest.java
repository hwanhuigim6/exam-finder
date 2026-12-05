package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.Samples;
import com.examfinder.model.DateRange;
import com.examfinder.model.ExamSchedule;
import com.examfinder.model.ExamStage;

class ExamStagesTest {

    @Test
    void 기술자격은_회차마다_필기와_실기_두_단계이고_날짜_순서다() {
        List<ExamStage> stages = ExamStages.from(Samples.rows("schedule-2026-T-1320.json"), "T");
        assertEquals(List.of("1회 필기", "1회 실기", "2회 필기", "2회 실기", "3회 필기", "3회 실기"),
                stages.stream().map(s -> s.round() + "회 " + s.name()).toList());
    }

    @Test
    void 같은_회차의_두_행은_접수_기간_두_개로_묶는다() {
        ExamStage written = ExamStages.from(Samples.rows("schedule-2026-T-1320.json"), "T").get(0);
        assertEquals(List.of(range(2026, 1, 12, 2026, 1, 15), range(2026, 1, 24, 2026, 1, 25)),
                written.registrations());
        assertEquals(range(2026, 1, 30, 2026, 3, 3), written.exam());
        assertEquals(LocalDate.of(2026, 3, 11), written.announce());
        assertFalse(written.practical());
        assertFalse(written.registrationMerged(), "필기의 빈자리 추가접수는 다른 행으로 온다");
    }

    @Test
    void 실기와_전문자격의_접수_기간은_빈자리_추가접수까지_합쳐_온다() {
        // 큐넷: 정보처리기사 2026년 1회 실기 접수 3.23–3.26, 빈자리 4.12–4.13 → API는 3.23–4.13 (PLAN.md 7.1의 8번)
        ExamStage practical = ExamStages.from(Samples.rows("schedule-2026-T-1320.json"), "T").get(1);
        assertEquals(List.of(range(2026, 3, 23, 2026, 4, 13)), practical.registrations());
        assertTrue(practical.registrationMerged());
        // 큐넷: 공인중개사 37회 접수 8.3–8.7, 빈자리 10.1–10.2 → API는 8.3–10.2
        ExamStage professional = ExamStages.from(Samples.rows("schedule-2026-S-9630.json"), "S").get(0);
        assertEquals(List.of(range(2026, 8, 3, 2026, 10, 2)), professional.registrations());
        assertTrue(professional.registrationMerged());
    }

    @Test
    void 실기는_접수_기간이_같아서_하나만_남고_실기_표시가_붙는다() {
        ExamStage practical = ExamStages.from(Samples.rows("schedule-2026-T-1320.json"), "T").get(1);
        assertEquals("실기", practical.name());
        assertTrue(practical.practical());
        assertEquals(1, practical.registrations().size());
        assertEquals(range(2026, 4, 18, 2026, 5, 6), practical.exam());
    }

    @Test
    void 필기_날짜가_모두_빈_0회는_실기만_만든다() {
        List<ExamStage> zero = ExamStages.from(Samples.rows("schedule-2026-T-7780.json"), "T").stream()
                .filter(s -> s.round() == 0).toList();
        assertEquals(1, zero.size());
        assertEquals("실기", zero.get(0).name());
    }

    @Test
    void 전문자격은_차수_이름으로_나누고_같은_날이면_1차가_먼저다() {
        List<ExamStage> stages = ExamStages.from(Samples.rows("schedule-2026-S-9630.json"), "S");
        assertEquals(List.of("1차", "2차"), stages.stream().map(ExamStage::name).toList());
        assertEquals(range(2026, 10, 31, 2026, 10, 31), stages.get(0).exam());
        assertFalse(stages.get(0).practical());
    }

    @Test
    void 전문자격_1차_2차_3차와_필기_면접을_읽는다() {
        assertEquals(List.of("1차", "2차", "3차"),
                ExamStages.from(Samples.rows("schedule-2026-S-9500.json"), "S").stream().map(ExamStage::name).toList());
        assertEquals(List.of("필기", "면접"),
                ExamStages.from(Samples.rows("schedule-2026-S-9660.json"), "S").stream().map(ExamStage::name).toList());
    }

    @Test
    void 차수_이름을_읽지_못하면_시험으로_쓴다() {
        assertEquals("시험", ExamStages.professionalStageName("전문자격 (2026년도 37회)"));
        assertEquals("시험", ExamStages.professionalStageName(null));
        assertEquals("2차", ExamStages.professionalStageName("전문자격 (2026년도 37회 2차)"));
    }

    @Test
    void 시험_날짜가_비면_날짜_미정으로_뒤에_둔다() {
        ExamSchedule noExamDate = new ExamSchedule(2027, 1, "국가기술자격 기사 (2027년도 제1회)",
                LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 15), null, null, null,
                null, null, null, null, null);
        ExamSchedule dated = new ExamSchedule(2027, 2, "국가기술자격 기사 (2027년도 제2회)",
                null, null, LocalDate.of(2027, 5, 1), LocalDate.of(2027, 5, 20), null,
                null, null, null, null, null);
        List<ExamStage> stages = ExamStages.from(List.of(noExamDate, dated), "T");
        assertEquals(2, stages.get(0).round());
        assertNull(stages.get(1).exam().start());
        assertTrue(stages.get(0).registrations().isEmpty());
    }

    private static DateRange range(int y1, int m1, int d1, int y2, int m2, int d2) {
        return new DateRange(LocalDate.of(y1, m1, d1), LocalDate.of(y2, m2, d2));
    }
}
