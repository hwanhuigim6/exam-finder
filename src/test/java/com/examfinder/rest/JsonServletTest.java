package com.examfinder.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;

class JsonServletTest {

    /** Tomcat처럼 UTF-8에 맞지 않는 바이트를 만나면 예외를 던지는 Reader. */
    private static Reader strictUtf8(byte[] bytes) {
        return new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder());
    }

    @Test
    void JSON_객체를_읽는다() throws Exception {
        JsonNode body = JsonServlet.parseJsonObject(strictUtf8(
                "{\"name\":\"겨울방학\"}".getBytes(StandardCharsets.UTF_8)));
        assertEquals("겨울방학", JsonServlet.text(body, "name"));
    }

    @Test
    void UTF_8이_아닌_본문은_500이_아니라_400이다() {
        // 2026-12-05: 한글을 CP949로 보낸 요청이 500 SERVER_ERROR가 되던 버그
        byte[] cp949 = "{\"name\":\"겨울방학\"}".getBytes(Charset.forName("MS949"));
        JsonServlet.HttpProblem e = assertThrows(JsonServlet.HttpProblem.class,
                () -> JsonServlet.parseJsonObject(strictUtf8(cp949)));
        assertEquals(400, e.status());
        assertEquals("INVALID_ENCODING", e.code());
    }

    @Test
    void 깨진_JSON은_400이다() {
        JsonServlet.HttpProblem e = assertThrows(JsonServlet.HttpProblem.class,
                () -> JsonServlet.parseJsonObject(new StringReader("{\"name\":")));
        assertEquals(400, e.status());
        assertEquals("INVALID_JSON", e.code());
    }

    @Test
    void 객체가_아닌_JSON은_400이다() {
        JsonServlet.HttpProblem e = assertThrows(JsonServlet.HttpProblem.class,
                () -> JsonServlet.parseJsonObject(new StringReader("[1, 2]")));
        assertEquals("INVALID_JSON", e.code());
    }

    @Test
    void 빈_본문은_400이다() {
        JsonServlet.HttpProblem e = assertThrows(JsonServlet.HttpProblem.class,
                () -> JsonServlet.parseJsonObject(new StringReader("")));
        assertEquals("INVALID_JSON", e.code());
    }
}
