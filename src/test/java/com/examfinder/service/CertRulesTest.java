package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CertRulesTest {

    @Test
    void 검색어의_모든_띄어쓰기를_뺀다() throws Exception {
        assertEquals("사회복지사1급", CertRules.optionalQuery("사회복지사 1급"));
        assertEquals("정보처리", CertRules.optionalQuery("  정보 처리\t"));
    }

    @Test
    void 전각_공백도_띄어쓰기로_본다() throws Exception {
        // 한글 자판에서 전각 공백(U+3000)이 들어가는 경우가 있다
        assertEquals("공인중개사", CertRules.optionalQuery("공인\u3000중개사"));
    }

    @Test
    void 검색어가_비면_null이다_모든_자격증을_보여_준다() throws Exception {
        assertNull(CertRules.optionalQuery(null));
        assertNull(CertRules.optionalQuery(""));
        assertNull(CertRules.optionalQuery("   \u3000 "));
    }

    @Test
    void 검색어는_띄어쓰기를_빼고_30자까지다() throws Exception {
        assertEquals("가".repeat(30), CertRules.optionalQuery("가".repeat(30)));
        assertEquals("가".repeat(30), CertRules.optionalQuery("가 ".repeat(30)));
        assertCode("QUERY_TOO_LONG", "가".repeat(31));
    }

    @Test
    void 이름의_띄어쓰기를_빼고_검색어가_들어_있는지_본다() {
        assertTrue(CertRules.nameMatches("사회복지사 1급", "복지사1급"));
        assertTrue(CertRules.nameMatches("정보처리기사", "정보처리"));
        assertTrue(CertRules.nameMatches("정보처리기사", "기사"));
        assertFalse(CertRules.nameMatches("정보처리기사", "정보보안"));
    }

    @Test
    void 영문자는_대소문자를_가리지_않는다() {
        assertTrue(CertRules.nameMatches("3D프린터운용기능사", "3d프린터"));
    }

    @Test
    void 퍼센트와_밑줄은_글자_그대로_찾는다() {
        // 3단계까지는 SQL LIKE로 찾아서 따로 막아야 했다. 지금은 Java의 contains라서 글자 그대로다
        assertFalse(CertRules.nameMatches("정보처리기사", "%"));
        assertFalse(CertRules.nameMatches("정보처리기사", "_"));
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
        InvalidInputException e = assertThrows(InvalidInputException.class, () -> CertRules.optionalQuery(rawQuery));
        assertEquals(code, e.code());
    }

    private static void assertJmCdCode(String code, String rawJmCd) {
        InvalidInputException e = assertThrows(InvalidInputException.class, () -> CertRules.checkJmCd(rawJmCd));
        assertEquals(code, e.code());
    }
}
