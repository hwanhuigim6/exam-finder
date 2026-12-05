package com.examfinder.rest;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.sql.SQLException;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.DbErrors;
import com.examfinder.service.ConflictException;
import com.examfinder.service.InvalidInputException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 우리 REST API 서블릿의 공통 부분: JSON 읽기·쓰기와 오류 응답.
 * 모든 오류는 같은 모양이다: {"error": {"code": "INVALID_PERIOD", "message": "…"}} (PLAN.md 8장).
 * 만들지 않은 요청 방식은 HTML 오류 화면 대신 JSON 405로 답한다.
 */
public abstract class JsonServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(JsonServlet.class.getName());

    protected static final ObjectMapper JSON = new ObjectMapper();

    /** 비는 기간 하나의 JSON은 100바이트 안팎이다. 이보다 크면 잘못된 요청으로 본다 [가정]. */
    private static final long MAX_BODY_BYTES = 16 * 1024;

    /** 서블릿이 할 일. 예외를 던지면 respond가 알맞은 오류 응답으로 바꾼다. */
    @FunctionalInterface
    protected interface Action {
        void run() throws Exception;
    }

    /** 요청 형식 자체가 틀렸을 때 (없는 주소, 지원하지 않는 형식 등). */
    protected static final class HttpProblem extends Exception {
        private static final long serialVersionUID = 1L;
        private final int status;
        private final String code;

        public HttpProblem(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        int status() {
            return status;
        }

        String code() {
            return code;
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        methodNotAllowed(resp);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        methodNotAllowed(resp);
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        methodNotAllowed(resp);
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        methodNotAllowed(resp);
    }

    protected static void respond(HttpServletResponse resp, Action action) throws IOException {
        try {
            action.run();
        } catch (HttpProblem e) {
            writeError(resp, e.status, e.code, e.getMessage());
        } catch (InvalidInputException e) {
            writeError(resp, HttpServletResponse.SC_BAD_REQUEST, e.code(), e.getMessage());
        } catch (ConflictException e) {
            writeError(resp, HttpServletResponse.SC_CONFLICT, e.code(), e.getMessage());
        } catch (MissingConfigException e) {
            LOG.warning(e.getMessage());
            writeError(resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "CONFIG_MISSING", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "DB 오류", e);
            int status = DbErrors.isSetupProblem(e) ? HttpServletResponse.SC_SERVICE_UNAVAILABLE
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            writeError(resp, status, "DB_ERROR", DbErrors.userMessage(e));
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "처리하지 못한 오류", e);
            writeError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR",
                    "서버에서 처리하지 못했습니다. 잠시 후 다시 시도하세요.");
        }
    }

    /** 본문이 application/json인 JSON 객체여야 한다. 다른 사이트의 폼이 몰래 보내는 요청도 이 검사로 막힌다 (PLAN.md 8장). */
    protected static JsonNode readJsonObject(HttpServletRequest req) throws HttpProblem, IOException {
        String type = req.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            throw new HttpProblem(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                    "본문은 Content-Type: application/json으로 보내 주세요.");
        }
        if (req.getContentLengthLong() > MAX_BODY_BYTES) {
            throw new HttpProblem(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "BODY_TOO_LARGE",
                    "요청 본문이 너무 큽니다.");
        }
        return parseJsonObject(req.getReader());
    }

    /** 본문 글자를 JSON 객체로 읽는다. 요청 객체 없이 시험할 수 있게 따로 둔다. */
    static JsonNode parseJsonObject(Reader reader) throws HttpProblem, IOException {
        JsonNode body;
        try {
            body = JSON.readTree(reader);
        } catch (JsonProcessingException e) {
            throw new HttpProblem(HttpServletResponse.SC_BAD_REQUEST, "INVALID_JSON", "JSON 형식이 맞지 않습니다.");
        } catch (CharacterCodingException e) {
            // Tomcat은 본문을 UTF-8로 읽다가 맞지 않는 바이트를 만나면 이 예외를 던진다 (예: 한글을 CP949로 보낸 경우).
            // 보낸 쪽이 고칠 문제이므로 500이 아니라 400으로 답한다.
            throw new HttpProblem(HttpServletResponse.SC_BAD_REQUEST, "INVALID_ENCODING",
                    "본문을 UTF-8 글자로 보내 주세요.");
        }
        if (body == null || !body.isObject()) {
            throw new HttpProblem(HttpServletResponse.SC_BAD_REQUEST, "INVALID_JSON", "JSON 객체({ … })를 보내 주세요.");
        }
        return body;
    }

    /** 문자열 값이면 그대로, 없거나 문자열이 아니면 null. 검사는 서비스의 규칙이 한다. */
    protected static String text(JsonNode body, String field) {
        JsonNode node = body.get(field);
        return node != null && node.isTextual() ? node.asText() : null;
    }

    /** /api/periods 뒤에 다른 경로가 붙었는가 (/api/periods/7). 끝의 "/"만 있는 것은 없는 것으로 본다. */
    protected static boolean hasSubPath(HttpServletRequest req) {
        String path = req.getPathInfo();
        return path != null && !path.equals("/");
    }

    /**
     * 주소 뒤에 붙은 한 칸 (/api/goals/1320 → "1320"). 없으면 null.
     * 두 칸 이상(/api/goals/1320/x)은 이 API에 없는 주소이므로 404를 던진다.
     */
    protected static String subPath(HttpServletRequest req) throws HttpProblem {
        if (!hasSubPath(req)) {
            return null;
        }
        String segment = req.getPathInfo().substring(1);
        if (segment.endsWith("/")) {
            segment = segment.substring(0, segment.length() - 1);
        }
        if (segment.isEmpty() || segment.contains("/")) {
            throw notFound();
        }
        return segment;
    }

    protected static HttpProblem notFound() {
        return new HttpProblem(HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "없는 주소입니다.");
    }

    protected static void writeJson(HttpServletResponse resp, int status, JsonNode body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        // 방문자마다 다른 자료이므로 브라우저나 중간 서버가 저장해 두지 않게 한다
        resp.setHeader("Cache-Control", "no-store");
        JSON.writeValue(resp.getWriter(), body);
    }

    private static void writeError(HttpServletResponse resp, int status, String code, String message)
            throws IOException {
        ObjectNode body = JSON.createObjectNode();
        ObjectNode error = body.putObject("error");
        error.put("code", code);
        error.put("message", message);
        writeJson(resp, status, body);
    }

    private static void methodNotAllowed(HttpServletResponse resp) throws IOException {
        writeError(resp, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "이 주소에서 쓸 수 없는 요청 방식입니다.");
    }
}
