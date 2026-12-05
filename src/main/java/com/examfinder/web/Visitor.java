package com.examfinder.web;

import java.security.SecureRandom;
import java.util.HexFormat;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 방문자(브라우저) 구분. 로그인 없이, 처음 온 브라우저에 무작위 ID 쿠키를 주고 그 ID로 자료를 나눈다 (PLAN.md 12장 결정 1).
 * 쿠키: 1년, HttpOnly(스크립트에서 못 읽음), SameSite=Lax(다른 사이트에서 보낸 POST에는 붙지 않음), https면 Secure.
 * 화면 서블릿과 REST 서블릿이 함께 쓴다.
 */
public final class Visitor {

    static final String COOKIE = "ef_id";
    private static final int ONE_YEAR = 365 * 24 * 60 * 60;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ATTR = Visitor.class.getName();

    private Visitor() {
    }

    /** 이 요청의 방문자 ID (16진수 32자리). 쿠키가 없거나 형식이 틀리면 새로 만들어 쿠키로 보낸다. 응답을 쓰기 전에 부른다. */
    public static String id(HttpServletRequest req, HttpServletResponse resp) {
        if (req.getAttribute(ATTR) instanceof String cached) {
            return cached;
        }
        String id = fromCookie(req);
        if (id == null) {
            id = newId();
            resp.addCookie(newCookie(req, id));
        }
        req.setAttribute(ATTR, id);
        return id;
    }

    static boolean isValid(String id) {
        return id != null && id.matches("[0-9a-f]{32}");
    }

    static String newId() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String fromCookie(HttpServletRequest req) {
        if (req.getCookies() == null) {
            return null;
        }
        for (Cookie c : req.getCookies()) {
            if (COOKIE.equals(c.getName()) && isValid(c.getValue())) {
                return c.getValue();
            }
        }
        return null;
    }

    private static Cookie newCookie(HttpServletRequest req, String id) {
        Cookie c = new Cookie(COOKIE, id);
        c.setPath(req.getContextPath().isEmpty() ? "/" : req.getContextPath());
        c.setMaxAge(ONE_YEAR);
        c.setHttpOnly(true);
        c.setSecure(req.isSecure());
        c.setAttribute("SameSite", "Lax");
        return c;
    }
}
