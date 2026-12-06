package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FetchState;
import com.examfinder.service.ExamFinder.Result;
import com.examfinder.service.ExamFinder.YearCoverage;
import com.examfinder.service.ExamMatcher.OverlapType;
import com.examfinder.service.StoredSchedules.CertSchedule;
import com.examfinder.service.StoredSchedules.Year;

/** 시험 찾기의 기간 거르기 (PLAN.md 12장 결정 6). 겹침 판정 자체는 ExamMatcherTest가 본다. */
class ExamFinderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    private static final List<Integer> SHOWN = List.of(2026, 2027);
    private static final DateRange WINTER = range("2026-12-21", "2027-02-28");
    private static final LocalDateTime MORNING = LocalDateTime.of(2026, 12, 6, 11, 0);
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 12, 6, 13, 5);

    private static final Cert INFO = new Cert("1320", "정보처리기사", "T", "기사", "정보통신", "정보기술");
    private static final Cert COOK = new Cert("7910", "한식조리기능사", "T", "기능사", "음식서비스", "조리");
    private static final Cert REALTOR = new Cert("9630", "공인중개사", "S", "전문자격", null, null);

    @Test
    void 기간과_겹치는_시험이_있는_자격증만_고르고_접수가_끝난_시험은_따로_모은다() {
        // 정보처리기사: 1.10–1.14 필기, 접수 12.20부터(예정) → 고름
        // 한식조리기능사: 12.26 필기, 접수 11.1–11.5(끝남) → 접수 끝난 시험으로만
        // 공인중개사: 3.10 시험 → 기간 밖이라 없음
        Result r = ExamFinder.find(List.of(
                cert(INFO, received(2026, MORNING, List.of()),
                        received(2027, MORNING, List.of(stage(2027, 1, "2026-12-20", "2026-12-24", "2027-01-10", "2027-01-14")))),
                cert(COOK, received(2026, MORNING, List.of(stage(2026, 4, "2026-11-01", "2026-11-05", "2026-12-26", "2026-12-26"))),
                        received(2027, MORNING, List.of())),
                cert(REALTOR, received(2026, MORNING, List.of()),
                        received(2027, MORNING, List.of(stage(2027, 1, "2027-01-20", "2027-01-24", "2027-03-10", "2027-03-10"))))),
                WINTER, SHOWN, TODAY);

        assertEquals(List.of("1320"), r.hits().stream().map(h -> h.cert().jmCd()).toList());
        assertEquals(OverlapType.FULL, r.hits().get(0).matches().get(0).overlap().type());
        assertEquals(List.of("7910"), r.closed().stream().map(m -> m.cert().jmCd()).toList());
        assertEquals(0, r.missingCerts());
    }

    @Test
    void 기간에_든_해마다_받은_종목과_일정이_나온_종목을_세고_받지_못한_종목은_빠졌다고_센다() {
        // 2027년: 정보처리기사는 일정이 나옴, 한식조리기능사는 받았지만 공고 전(0행), 공인중개사는 아직 받지 못함
        Result r = ExamFinder.find(List.of(
                cert(INFO, received(2026, MORNING, List.of()),
                        received(2027, MORNING, List.of(stage(2027, 1, "2027-01-02", "2027-01-05", "2027-03-01", "2027-03-05")))),
                cert(COOK, received(2026, MORNING, List.of()), received(2027, MORNING, List.of())),
                cert(REALTOR, received(2026, MORNING, List.of()), new Year(2027, null, List.of(), true))),
                WINTER, SHOWN, TODAY);

        assertEquals(List.of(new YearCoverage(2026, 3, 3, 0), new YearCoverage(2027, 3, 2, 1)), r.coverage());
        assertEquals(1, r.missingCerts(), "2027년을 받지 못한 공인중개사");
        assertEquals(List.of(), r.unsupportedYears());
    }

    @Test
    void 실패만_한_해도_받지_못한_것으로_센다() {
        FetchState failed = new FetchState("9630", 2027, null, 0, MORNING, "TIMEOUT");
        Result r = ExamFinder.find(List.of(cert(REALTOR, received(2026, MORNING, List.of()),
                new Year(2027, failed, List.of(), true))), WINTER, SHOWN, TODAY);

        assertEquals(1, r.missingCerts());
        assertEquals(List.of(new YearCoverage(2026, 1, 1, 0), new YearCoverage(2027, 1, 0, 0)), r.coverage());
    }

    @Test
    void 올해_안의_기간은_내년_일정을_보지_않는다() {
        Result r = ExamFinder.find(List.of(cert(REALTOR, received(2026, MORNING, List.of()),
                new Year(2027, null, List.of(), true))), range("2026-12-21", "2026-12-31"), SHOWN, TODAY);

        assertEquals(List.of(new YearCoverage(2026, 1, 1, 0)), r.coverage());
        assertEquals(0, r.missingCerts(), "2027년을 받지 못했어도 이 기간과는 상관없다");
    }

    @Test
    void 일정을_받지_않는_해는_따로_알리고_이미_지난_해는_보지_않는다() {
        Result next = ExamFinder.find(List.of(), range("2027-06-01", "2028-05-31"), SHOWN, TODAY);
        assertEquals(List.of(2028), next.unsupportedYears());
        assertEquals(List.of(new YearCoverage(2027, 0, 0, 0)), next.coverage());

        // 2025년 12월에 시작해 아직 끝나지 않은 기간: 지난 날은 견주지 않으므로 2025년을 "받지 않는 해"로 알리지 않는다
        Result started = ExamFinder.find(List.of(), range("2025-12-10", "2026-12-09"), SHOWN, TODAY);
        assertEquals(List.of(), started.unsupportedYears());
        assertEquals(List.of(2026), started.coverage().stream().map(YearCoverage::year).toList());
    }

    @Test
    void 견준_일정을_받은_때의_가장_이른_것과_늦은_것() {
        Result r = ExamFinder.find(List.of(
                cert(INFO, received(2026, NOON, List.of()), received(2027, MORNING, List.of())),
                cert(COOK, received(2026, MORNING.plusMinutes(30), List.of()), new Year(2027, null, List.of(), true))),
                WINTER, SHOWN, TODAY);
        assertEquals(MORNING, r.oldestFetch());
        assertEquals(NOON, r.newestFetch());

        Result none = ExamFinder.find(List.of(cert(COOK, new Year(2026, null, List.of(), true),
                new Year(2027, null, List.of(), true))), WINTER, SHOWN, TODAY);
        assertNull(none.oldestFetch());
        assertNull(none.newestFetch());
    }

    private static CertSchedule cert(Cert cert, Year... years) {
        return new CertSchedule(cert, List.of(years));
    }

    private static Year received(int year, LocalDateTime at, List<ExamStage> stages) {
        return new Year(year, new FetchState("0000", year, at, stages.size(), at, null), stages, false);
    }

    /** 필기 하나. 접수 기간과 시험 기간만 쓴다. */
    private static ExamStage stage(int year, int round, String regStart, String regEnd, String examStart, String examEnd) {
        return new ExamStage(year, round, "필기", false, List.of(range(regStart, regEnd)), false,
                range(examStart, examEnd), null);
    }

    private static DateRange range(String start, String end) {
        return new DateRange(LocalDate.parse(start), LocalDate.parse(end));
    }
}
