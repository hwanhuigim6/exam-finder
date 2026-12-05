package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CertRulesTest {

    @Test
    void 검색어의_모든_띄어쓰기를_뺀다() throws Exception {
        assertEquals("사회복지사1급", CertRules.compactQuery("사회복지사 1급"));
        assertEquals("정보처리", CertRules.compactQuery("  정보 처리\t"));
    }

    @Test
    void 전각_공백도_띄어쓰기로_본다() throws Exception {
        // 한글 자판에서 전각 공백(U+3000)이 들어가는 경우가 있다
        assertEquals("공인중개사", CertRules.compactQuery("공인\u3000중개사"));
    }

    @Test
    void 검색어가_비면_거절한다() {
        assertCode("QUERY_REQUIRED", null);
        assertCode("QUERY_REQUIRED", "");
        assertCode("QUERY_REQUIRED", "   \u3000 ");
    }

    @Test
    void 검색어는_띄어쓰기를_빼고_30자까지다() throws Exception {
        assertEquals("가".repeat(30), CertRules.compactQuery("가".repeat(30)));
        assertEquals("가".repeat(30), CertRules.compactQuery("가 ".repeat(30)));
        assertCode("QUERY_TOO_LONG", "가".repeat(31));
    }

    @Test
    void LIKE_특수문자는_글자_그대로_찾게_이스케이프한다() {
        assertEquals("100!%", CertRules.escapeLike("100%"));
        assertEquals("a!_b", CertRules.escapeLike("a_b"));
        assertEquals("!!", CertRules.escapeLike("!"));
        assertEquals("정보처리", CertRules.escapeLike("정보처리"));
    }

    @Test
    void 포함_패턴과_시작_패턴() {
        assertEquals("%정보처리%", CertRules.containsPattern("정보처리"));
        assertEquals("정보처리%", CertRules.prefixPattern("정보처리"));
        assertEquals("%!%%", CertRules.containsPattern("%"));
    }

    @Test
    void 종목코드는_숫자_4자리이고_앞뒤_공백은_지운다() throws Exception {
        assertEquals("1320", CertRules.checkJmCd(" 1320 "));
        assertEquals("0752", CertRules.checkJmCd("0752"));
    }

    @Test
    void 종목코드가_없거나_모양이_다르면_거절한다() {
        assertJmCdCode("CODE_REQUIRED", null);
        assertJmCdCode("CODE_REQUIRED", "  ");
        assertJmCdCode("INVALID_CODE", "132");
        assertJmCdCode("INVALID_CODE", "13200");
        assertJmCdCode("INVALID_CODE", "abcd");
        assertJmCdCode("INVALID_CODE", "13 20");
        // 전각 숫자는 \d에 맞지 않아야 한다 (DB에는 반각 숫자만 있다)
        assertJmCdCode("INVALID_CODE", "１３２０");
    }

    private static void assertCode(String code, String rawQuery) {
        InvalidInputException e = assertThrows(InvalidInputException.class, () -> CertRules.compactQuery(rawQuery));
        assertEquals(code, e.code());
    }

    private static void assertJmCdCode(String code, String rawJmCd) {
        InvalidInputException e = assertThrows(InvalidInputException.class, () -> CertRules.checkJmCd(rawJmCd));
        assertEquals(code, e.code());
    }
}
