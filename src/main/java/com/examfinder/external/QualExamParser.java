package com.examfinder.external;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.examfinder.external.ExternalApiException.Kind;
import com.examfinder.model.ExamSchedule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 시험일정 API의 응답(JSON)을 읽는다. 네트워크 없이 시험할 수 있게 HTTP 요청과 나눠 둔다.
 * 응답 모양은 2026-12-05에 실제로 받은 것을 따른다 (PLAN.md 7.1, src/test/resources/samples/).
 */
public final class QualExamParser {

    /** 한 페이지: 조건에 맞는 전체 건수와 이 페이지의 행. */
    public record Page(int totalCount, List<ExamSchedule> items) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    // uuuu: 연도를 그대로 읽는다. STRICT: 2월 30일 같은 날짜를 고쳐 주지 않고 오류로 본다.
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);

    /** 공공데이터포털 오류 코드 중 키 문제 (20 접근 거부, 30 등록되지 않은 키, 31 기한 만료) [확인: 20, 30]. */
    private static final Set<String> KEY_CODES = Set.of("20", "30", "31");
    private static final String QUOTA_CODE = "22";

    /** 이 API의 키 오류는 JSON으로 왔지만 [확인], 다른 오류는 포털 공통 XML로 올 수 있다고 보고 XML에서도 코드를 찾는다 [가정]. */
    private static final Pattern XML_REASON = Pattern.compile("<returnReasonCode>\\s*(\\d+)\\s*</returnReasonCode>");

    private QualExamParser() {
    }

    public static Page parse(int httpStatus, String body) throws ExternalApiException {
        String text = body == null ? "" : body.strip();
        if (text.startsWith("<")) {
            throw portalError(xmlReasonCode(text), httpStatus);
        }
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new ExternalApiException(httpStatus == 200 ? Kind.BAD_RESPONSE : Kind.UNAVAILABLE,
                    "JSON이 아닌 응답 (HTTP " + httpStatus + ")", e);
        }
        if (root == null || !root.isObject()) {
            throw new ExternalApiException(Kind.BAD_RESPONSE, "빈 응답 (HTTP " + httpStatus + ")");
        }
        // 키 오류 등은 정상 응답과 모양이 다르다: {"OpenAPI_ServiceResponse": {"cmmMsgHeader": {...}}}
        JsonNode portal = root.path("OpenAPI_ServiceResponse").path("cmmMsgHeader");
        if (!portal.isMissingNode()) {
            throw portalError(portal.path("returnReasonCode").asText(""), httpStatus);
        }
        if (httpStatus != 200) {
            throw new ExternalApiException(Kind.UNAVAILABLE, "HTTP " + httpStatus);
        }
        String resultCode = root.path("header").path("resultCode").asText("");
        if (!"00".equals(resultCode)) {
            throw new ExternalApiException(Kind.UNAVAILABLE,
                    "resultCode " + resultCode + " " + root.path("header").path("resultMsg").asText(""));
        }
        JsonNode bodyNode = root.path("body");
        if (!bodyNode.isObject()) {
            throw new ExternalApiException(Kind.BAD_RESPONSE, "body가 없음");
        }
        List<ExamSchedule> items = new ArrayList<>();
        for (JsonNode item : itemNodes(bodyNode.path("items"))) {
            items.add(readItem(item));
        }
        return new Page(readInt(bodyNode.path("totalCount"), "totalCount"), items);
    }

    /**
     * 실제 응답은 배열이다 ("items": [...], 0건이면 []).
     * 모양이 바뀌어 {"item": [...]}, {"item": {...}}, ""로 와도 읽을 수 있게 함께 받는다 [가정: 아직 본 적은 없음].
     */
    private static List<JsonNode> itemNodes(JsonNode items) throws ExternalApiException {
        List<JsonNode> list = new ArrayList<>();
        if (items.isMissingNode() || items.isNull() || (items.isTextual() && items.asText().isBlank())) {
            return list;
        }
        JsonNode array = items.isObject() ? items.path("item") : items;
        if (array.isArray()) {
            array.forEach(list::add);
        } else if (array.isObject()) {
            list.add(array);
        } else if (!array.isMissingNode()) {
            throw new ExternalApiException(Kind.BAD_RESPONSE, "items 모양이 다름");
        }
        return list;
    }

    private static ExamSchedule readItem(JsonNode item) throws ExternalApiException {
        String description = item.path("description").asText("").strip();
        return new ExamSchedule(
                readInt(item.path("implYy"), "implYy"),
                readInt(item.path("implSeq"), "implSeq"),
                description,
                readDate(item, "docRegStartDt"),
                readDate(item, "docRegEndDt"),
                readDate(item, "docExamStartDt"),
                readDate(item, "docExamEndDt"),
                readDate(item, "docPassDt"),
                readDate(item, "pracRegStartDt"),
                readDate(item, "pracRegEndDt"),
                readDate(item, "pracExamStartDt"),
                readDate(item, "pracExamEndDt"),
                readDate(item, "pracPassDt"));
    }

    /** implSeq는 숫자(3), implYy는 문자열("2026")로 온다. 둘 다 받는다. */
    private static int readInt(JsonNode node, String field) throws ExternalApiException {
        if (node.isInt()) {
            return node.asInt();
        }
        if (node.isTextual()) {
            try {
                return Integer.parseInt(node.asText().strip());
            } catch (NumberFormatException e) {
                // 아래에서 함께 처리한다
            }
        }
        throw new ExternalApiException(Kind.BAD_RESPONSE, field + " 값이 숫자가 아님: " + node);
    }

    /** "20260801" → 2026-08-01, 빈 문자열이나 null → null. */
    static LocalDate readDate(JsonNode item, String field) throws ExternalApiException {
        JsonNode node = item.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        String text = node.asText("").strip();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text, DATE);
        } catch (DateTimeParseException e) {
            throw new ExternalApiException(Kind.BAD_RESPONSE, field + " 날짜 형식이 다름: " + text, e);
        }
    }

    private static String xmlReasonCode(String xml) {
        Matcher m = XML_REASON.matcher(xml);
        return m.find() ? m.group(1) : "";
    }

    private static ExternalApiException portalError(String code, int httpStatus) {
        Kind kind;
        if (QUOTA_CODE.equals(code)) {
            kind = Kind.QUOTA_EXCEEDED;
        } else if (KEY_CODES.contains(code)) {
            kind = Kind.KEY_REJECTED;
        } else {
            kind = Kind.UNAVAILABLE;
        }
        return new ExternalApiException(kind, "공공데이터포털 오류 코드 " + (code.isEmpty() ? "없음" : code)
                + " (HTTP " + httpStatus + ")");
    }
}
