package com.examfinder.service;

import java.util.Locale;

/**
 * 자격증 검색어와 종목코드 검사 (PLAN.md 8장). DB와 화면 없이 테스트할 수 있다.
 */
public final class CertRules {

    /** 종목명은 가장 긴 것이 19자다 (2026-12-06 목록). 넉넉히 30자까지 받는다. */
    public static final int QUERY_MAX = 30;

    private CertRules() {
    }

    /**
     * 검색어에서 모든 공백을 뺀다. "사회복지사 1급"처럼 이름에 띄어쓰기가 있는 종목이 있어서,
     * 이름과 검색어 모두 띄어쓰기를 빼고 비교한다. 검색어는 없어도 된다 (모든 자격증을 보여 줌).
     *
     * @return 띄어쓰기를 뺀 검색어. 비었으면 null
     */
    public static String optionalQuery(String raw) throws InvalidInputException {
        String compact = compact(raw);
        if (compact.isEmpty()) {
            return null;
        }
        if (compact.codePointCount(0, compact.length()) > QUERY_MAX) {
            throw new InvalidInputException("QUERY_TOO_LONG", "검색어는 " + QUERY_MAX + "자까지 적을 수 있습니다.");
        }
        return compact;
    }

    /**
     * 띄어쓰기를 뺀 종목명에 검색어가 들어 있는지. 영문자는 대소문자를 가리지 않는다 (예: 3d → 3D프린터운용기능사).
     *
     * @param compactQuery optionalQuery가 돌려준 검색어
     */
    public static boolean nameMatches(String name, String compactQuery) {
        return compact(name).toLowerCase(Locale.ROOT).contains(compactQuery.toLowerCase(Locale.ROOT));
    }

    /** 반각 공백, 탭, 전각 공백(U+3000)을 모두 뺀다. */
    private static String compact(String text) {
        return text == null ? "" : text.replaceAll("[\\s\\u3000]+", "");
    }

    /** 종목코드는 숫자 4자리 문자다 (예: 1320, 0752). 앞뒤 공백은 지운다. */
    public static String checkJmCd(String raw) throws InvalidInputException {
        String code = raw == null ? "" : raw.strip();
        if (code.isEmpty()) {
            // 숫자(1320)로 보내도 여기로 온다. 숫자로 받으면 0752의 앞 0이 사라지므로 문자열만 받는다.
            throw new InvalidInputException("CODE_REQUIRED", "담을 자격증의 종목코드(jmCd)를 문자열로 보내 주세요. 예: \"1320\"");
        }
        if (!code.matches("\\d{4}")) {
            throw new InvalidInputException("INVALID_CODE", "종목코드는 숫자 4자리입니다. 예: 1320");
        }
        return code;
    }
}
