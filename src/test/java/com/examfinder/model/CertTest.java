package com.examfinder.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CertTest {

    @Test
    void 자격_구분_이름() {
        assertEquals("국가기술자격", new Cert("1320", "정보처리기사", "T", "기사", "정보통신", "정보기술").qualificationName());
        assertEquals("국가전문자격", new Cert("9630", "공인중개사", "S", "전문자격", null, null).qualificationName());
    }
}
