package com.examfinder.model;

/**
 * 국가자격 종목 하나 (cert 테이블).
 *
 * @param jmCd 종목코드 4자리 문자 (예: "1320", "0752")
 * @param qualgbCd "T" 국가기술자격, "S" 국가전문자격
 * @param grade 기술사, 기능장, 기사, 산업기사, 기능사, 전문자격
 * @param fieldGroup 큰 직무분야 (대직무분야, 예: "건설"). 전문자격은 null
 * @param field 작은 직무분야 (중직무분야, 예: "건축"). 전문자격은 null
 */
public record Cert(String jmCd, String name, String qualgbCd, String grade, String fieldGroup, String field) {

    public String qualificationName() {
        return "S".equals(qualgbCd) ? "국가전문자격" : "국가기술자격";
    }
}
