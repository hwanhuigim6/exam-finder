package com.examfinder.service;

/**
 * 자격증 검색어와 종목코드 검사 (PLAN.md 8장). DB와 화면 없이 테스트할 수 있다.
 */
public final class CertRules {

    /** 종목명은 가장 긴 것이 19자다 (2026-12-06 목록). 넉넉히 30자까지 받는다. */
    public static final int QUERY_MAX = 30;

    /** 검색 결과는 20개까지 보여 준다. 더 있으면 더 자세히 적으라고 안내한다. */
    public static final int RESULT_MAX = 20;

    /** LIKE의 이스케이프 문자. 역슬래시는 Java 문자열과 MySQL 설정에 따라 뜻이 달라져서 '!'를 쓴다. */
    private static final char LIKE_ESCAPE = '!';

    private CertRules() {
    }

    /**
     * 검색어에서 모든 공백을 뺀다. "사회복지사 1급"처럼 이름에 띄어쓰기가 있는 종목이 있어서,
     * 이름과 검색어 모두 띄어쓰기를 빼고 비교한다.
     */
    public static String compactQuery(String raw) throws InvalidInputException {
        String compact = raw == null ? "" : raw.replaceAll("[\\s\\u3000]+", "");
        if (compact.isEmpty()) {
            throw new InvalidInputException("QUERY_REQUIRED", "찾을 자격증 이름을 적어 주세요. 예: 정보처리");
        }
        if (compact.codePointCount(0, compact.length()) > QUERY_MAX) {
            throw new InvalidInputException("QUERY_TOO_LONG", "검색어는 " + QUERY_MAX + "자까지 적을 수 있습니다.");
        }
        return compact;
    }

    /** 이름 어디에든 검색어가 들어 있는 것 (%검색어%). 사용자가 적은 %와 _는 글자 그대로 찾는다. */
    public static String containsPattern(String compactQuery) {
        return "%" + escapeLike(compactQuery) + "%";
    }

    /** 검색어로 시작하는 것 (검색어%). */
    public static String prefixPattern(String compactQuery) {
        return escapeLike(compactQuery) + "%";
    }

    static String escapeLike(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (char ch : text.toCharArray()) {
            if (ch == '%' || ch == '_' || ch == LIKE_ESCAPE) {
                sb.append(LIKE_ESCAPE);
            }
            sb.append(ch);
        }
        return sb.toString();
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
