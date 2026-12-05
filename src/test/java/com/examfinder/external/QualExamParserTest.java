package com.examfinder.external;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.examfinder.Samples;
import com.examfinder.external.ExternalApiException.Kind;
import com.examfinder.model.ExamSchedule;

/** 2026-12-05에 실제로 받은 응답(samples/)으로 시험한다. */
class QualExamParserTest {

    @Test
    void 기술자격_정보처리기사_2026년_6행을_읽는다() throws Exception {
        QualExamParser.Page page = QualExamParser.parse(200, sample("schedule-2026-T-1320.json"));
        assertEquals(6, page.totalCount());
        assertEquals(6, page.items().size());
        ExamSchedule first = page.items().get(0);
        assertEquals(2026, first.implYear());
        assertEquals(3, first.implSeq());
        assertEquals("국가기술자격 기사 (2026년도 제3회)", first.description());
        assertEquals(LocalDate.of(2026, 8, 1), first.docRegStart());
        assertEquals(LocalDate.of(2026, 9, 1), first.docExamEnd());
        assertEquals(LocalDate.of(2026, 12, 11), first.pracPass());
    }

    @Test
    void 전문자격은_실기_칸의_빈_문자열을_null로_읽는다() throws Exception {
        QualExamParser.Page page = QualExamParser.parse(200, sample("schedule-2026-S-9630.json"));
        assertEquals(2, page.items().size());
        ExamSchedule second = page.items().get(0);
        assertEquals("전문자격 (2026년도 37회 2차)", second.description());
        assertEquals(37, second.implSeq());
        assertEquals(LocalDate.of(2026, 10, 31), second.docExamStart());
        assertNull(second.pracRegStart());
        assertNull(second.pracPass());
        assertTrue(second.hasWrittenDates());
        assertTrue(!second.hasPracticalDates());
    }

    @Test
    void 필기_날짜가_모두_빈_0회도_읽는다() throws Exception {
        QualExamParser.Page page = QualExamParser.parse(200, sample("schedule-2026-T-7780.json"));
        ExamSchedule zero = page.items().stream().filter(r -> r.implSeq() == 0).findFirst().orElseThrow();
        assertTrue(!zero.hasWrittenDates());
        assertTrue(zero.hasPracticalDates());
    }

    @Test
    void 공고_전이면_0건이다() throws Exception {
        QualExamParser.Page page = QualExamParser.parse(200, sample("schedule-2027-T-1320-empty.json"));
        assertEquals(0, page.totalCount());
        assertTrue(page.items().isEmpty());
    }

    @Test
    void 틀린_키와_키_없음은_키_문제로_본다() {
        assertKind(Kind.KEY_REJECTED, 403, sample("error-invalid-key.json"));
        assertKind(Kind.KEY_REJECTED, 401, sample("error-no-key.json"));
    }

    @Test
    void 오류_코드_22는_하루_한도_초과다() {
        String quota = """
                {"OpenAPI_ServiceResponse": {"cmmMsgHeader": {"errMsg": "LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR",
                 "returnReasonCode": "22"}}}""";
        assertKind(Kind.QUOTA_EXCEEDED, 429, quota);
    }

    @Test
    void XML로_온_오류도_코드를_읽는다() {
        String xml = """
                <OpenAPI_ServiceResponse><cmmMsgHeader><errMsg>SERVICE ERROR</errMsg>
                <returnReasonCode>22</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>""";
        assertKind(Kind.QUOTA_EXCEEDED, 200, xml);
        assertKind(Kind.UNAVAILABLE, 502, "<html><body>Bad Gateway</body></html>");
    }

    @Test
    void 정상_모양이_아니면_일시_장애나_응답_오류로_본다() {
        assertKind(Kind.UNAVAILABLE, 500, "Internal Server Error");
        assertKind(Kind.BAD_RESPONSE, 200, "not json");
        assertKind(Kind.UNAVAILABLE, 200, """
                {"header": {"resultCode": "99", "resultMsg": "UNKNOWN ERROR"}, "body": {}}""");
    }

    @Test
    void 달력에_없는_날짜는_고쳐_주지_않고_응답_오류로_본다() {
        String body = sample("schedule-2026-S-9630.json").replace("20261031", "20260231");
        assertKind(Kind.BAD_RESPONSE, 200, body);
    }

    @Test
    void items가_item_객체_하나로_와도_읽는다() throws Exception {
        String body = """
                {"header": {"resultCode": "00"}, "body": {"totalCount": 1, "items": {"item":
                 {"implYy": "2027", "implSeq": "1", "description": "국가기술자격 기술사 (2027년도 제141회)",
                  "docRegStartDt": "20270105", "docRegEndDt": "", "docExamStartDt": "", "docExamEndDt": "",
                  "docPassDt": "", "pracRegStartDt": "", "pracRegEndDt": "", "pracExamStartDt": "",
                  "pracExamEndDt": "", "pracPassDt": ""}}}}""";
        QualExamParser.Page page = QualExamParser.parse(200, body);
        assertEquals(1, page.items().size());
        assertEquals(1, page.items().get(0).implSeq());
        assertEquals(LocalDate.of(2027, 1, 5), page.items().get(0).docRegStart());
    }

    private static void assertKind(Kind kind, int status, String body) {
        ExternalApiException e = assertThrows(ExternalApiException.class, () -> QualExamParser.parse(status, body));
        assertEquals(kind, e.kind());
    }

    private static String sample(String name) {
        return Samples.text(name);
    }
}
