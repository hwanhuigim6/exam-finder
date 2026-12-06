package com.examfinder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.examfinder.model.Cert;
import com.examfinder.service.CertCatalog.Group;
import com.examfinder.service.CertCatalog.Item;

class CertCatalogTest {

    // 실제 cert 테이블의 값 (2026-12-06 종목 목록 API). 일부러 가나다순이 아닌 차례로 둔다.
    private static final Cert ARCHITECT = tech("1630", "건축기사", "기사", "건설", "건축");
    private static final Cert CIVIL = tech("1250", "토목기사", "기사", "건설", "토목");
    private static final Cert LANDSCAPE = tech("1370", "조경기사", "기사", "건설", "조경");
    private static final Cert ARCH_INDUSTRIAL = tech("2530", "건축산업기사", "산업기사", "건설", "건축");
    private static final Cert INFO = tech("1320", "정보처리기사", "기사", "정보통신", "정보기술");
    private static final Cert INFO_INDUSTRIAL = tech("2290", "정보처리산업기사", "산업기사", "정보통신", "정보기술");
    private static final Cert COOK = tech("7910", "한식조리기능사", "기능사", "음식서비스", "조리");
    private static final Cert PRINTER = tech("7785", "3D프린터운용기능사", "기능사", "전기.전자", "전자");
    private static final Cert BROKER = pro("9630", "공인중개사");
    private static final Cert YOUTH = pro("9753", "1급 청소년상담사");
    private static final Cert SOCIAL = pro("9738", "사회복지사 1급");

    private static final List<Cert> ALL = List.of(BROKER, INFO_INDUSTRIAL, CIVIL, SOCIAL, COOK, ARCHITECT, YOUTH,
            PRINTER, LANDSCAPE, INFO, ARCH_INDUSTRIAL);

    @Test
    void 큰_분야는_가나다순이고_국가전문자격은_맨_끝이다() {
        List<String> names = CertCatalog.build(ALL, Set.of(), null, null).stream().map(Group::name).toList();
        assertEquals(List.of("건설", "음식서비스", "전기.전자", "정보통신", "국가전문자격"), names);
    }

    @Test
    void 분야_고르기의_선택지도_같은_차례다() {
        assertEquals(List.of("건설", "음식서비스", "전기.전자", "정보통신", "국가전문자격"), CertCatalog.groupNames(ALL));
    }

    @Test
    void 큰_분야_안에서_작은_분야와_종목명이_가나다순이다() {
        Group building = CertCatalog.build(ALL, Set.of(), null, "건설").get(0);
        assertEquals(List.of("건축", "조경", "토목"), building.subGroups().stream().map(CertCatalog.SubGroup::name).toList());
        assertEquals(List.of("건축기사", "건축산업기사"), names(building.subGroups().get(0).items()));
        assertEquals(4, building.count());
        assertTrue(building.showsSubTitles());
    }

    @Test
    void 국가전문자격은_작은_분야_없이_한_묶음이고_숫자로_시작하는_이름이_먼저다() {
        Group pro = CertCatalog.build(ALL, Set.of(), null, CertCatalog.PROFESSIONAL).get(0);
        assertEquals(1, pro.subGroups().size());
        assertNull(pro.subGroups().get(0).name());
        assertFalse(pro.showsSubTitles());
        assertEquals(List.of("1급 청소년상담사", "공인중개사", "사회복지사 1급"), names(pro.subGroups().get(0).items()));
    }

    @Test
    void 작은_분야가_하나뿐이면_작은_제목을_보여_주지_않는다() {
        Group info = CertCatalog.build(ALL, Set.of(), null, "정보통신").get(0);
        assertFalse(info.showsSubTitles());
        // 가나다순: 정보처리기사(기) < 정보처리산업기사(산)
        assertEquals(List.of("정보처리기사", "정보처리산업기사"), names(info.subGroups().get(0).items()));
    }

    @Test
    void 검색어로_좁히면_맞는_종목이_있는_분야만_남는다() {
        List<Group> groups = CertCatalog.build(ALL, Set.of(), "정보처리", null);
        assertEquals(List.of("정보통신"), groups.stream().map(Group::name).toList());
        assertEquals(2, groups.get(0).count());
    }

    @Test
    void 검색어와_분야를_함께_쓰면_둘_다_맞는_것만_남는다() {
        assertEquals(List.of("건축산업기사"), names(CertCatalog.flatten(CertCatalog.build(ALL, Set.of(), "산업", "건설"))));
        assertTrue(CertCatalog.build(ALL, Set.of(), "정보처리", "건설").isEmpty());
    }

    @Test
    void 이미_담은_종목은_added로_표시한다() {
        List<Item> items = CertCatalog.flatten(CertCatalog.build(ALL, Set.of("1320"), "정보처리", null));
        assertEquals(List.of(true, false), items.stream().map(Item::added).toList());
    }

    @Test
    void flatten은_화면과_같은_차례로_한_줄로_편다() {
        List<String> names = names(CertCatalog.flatten(CertCatalog.build(ALL, Set.of(), null, null)));
        assertEquals(List.of("건축기사", "건축산업기사", "조경기사", "토목기사", "한식조리기능사", "3D프린터운용기능사",
                "정보처리기사", "정보처리산업기사", "1급 청소년상담사", "공인중개사", "사회복지사 1급"), names);
    }

    @Test
    void 분야_이름은_목록에_있는_것만_받는다() throws Exception {
        List<String> groupNames = CertCatalog.groupNames(ALL);
        assertNull(CertCatalog.checkGroup(null, groupNames));
        assertNull(CertCatalog.checkGroup("  ", groupNames));
        assertEquals("건설", CertCatalog.checkGroup(" 건설 ", groupNames));
        assertEquals("국가전문자격", CertCatalog.checkGroup("국가전문자격", groupNames));
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> CertCatalog.checkGroup("건축", groupNames));
        assertEquals("INVALID_GROUP", e.code());
    }

    private static List<String> names(List<Item> items) {
        return items.stream().map(i -> i.cert().name()).toList();
    }

    private static Cert tech(String jmCd, String name, String grade, String fieldGroup, String field) {
        return new Cert(jmCd, name, "T", grade, fieldGroup, field);
    }

    private static Cert pro(String jmCd, String name) {
        return new Cert(jmCd, name, "S", "전문자격", null, null);
    }
}
