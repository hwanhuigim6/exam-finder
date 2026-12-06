package com.examfinder.service;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.examfinder.model.Cert;

/**
 * 자격증 목록을 큰 분야 → 작은 분야로 묶고, 묶음과 종목을 가나다순으로 줄 세운다 (PLAN.md 12장 결정 7).
 * 검색어와 분야로 좁힐 수 있다. DB와 화면 없이 테스트할 수 있다.
 */
public final class CertCatalog {

    /** 큰 분야가 없는 국가전문자격을 묶는 이름. 분야 고르기에도 이 이름으로 나오고, 언제나 맨 끝에 둔다. */
    public static final String PROFESSIONAL = "국가전문자격";

    /** 한글 가나다순. 숫자로 시작하는 이름(예: 1급 청소년상담사)은 한글보다 앞에 온다. */
    private static final Comparator<String> KOREAN = Collator.getInstance(Locale.KOREAN)::compare;

    /** @param added 이 방문자가 이미 담았는지 */
    public record Item(Cert cert, boolean added) {
    }

    /** @param name 작은 분야 이름. 국가전문자격은 작은 분야가 없어서 null */
    public record SubGroup(String name, List<Item> items) {
    }

    /** @param count 이 묶음에 든 종목 수 (좁힌 뒤) */
    public record Group(String name, int count, List<SubGroup> subGroups) {

        /** 작은 분야 제목을 보여 줄까. 작은 분야가 하나뿐이면 큰 분야 이름과 겹치므로 보여 주지 않는다. */
        public boolean showsSubTitles() {
            return subGroups.size() > 1;
        }
    }

    private CertCatalog() {
    }

    /** 자격증이 들어가는 큰 분야 묶음의 이름. */
    public static String groupNameOf(Cert cert) {
        return cert.fieldGroup() == null ? PROFESSIONAL : cert.fieldGroup();
    }

    /** 분야 고르기의 선택지: 큰 분야 이름 가나다순, 국가전문자격은 맨 끝. */
    public static List<String> groupNames(List<Cert> all) {
        Set<String> names = new TreeSet<>(groupOrder());
        all.forEach(cert -> names.add(groupNameOf(cert)));
        return List.copyOf(names);
    }

    /**
     * 주소의 분야 이름을 확인한다.
     *
     * @return 비었으면 null (모든 분야)
     * @throws InvalidInputException 목록에 없는 분야
     */
    public static String checkGroup(String raw, List<String> groupNames) throws InvalidInputException {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty()) {
            return null;
        }
        if (!groupNames.contains(name)) {
            throw new InvalidInputException("INVALID_GROUP", "없는 분야입니다. 분야 목록에서 골라 주세요.");
        }
        return name;
    }

    /**
     * @param mine 이 방문자가 담은 종목코드
     * @param compactQuery 띄어쓰기를 뺀 검색어 (CertRules.optionalQuery). null이면 이름으로 좁히지 않는다
     * @param group 큰 분야 이름 (checkGroup). null이면 모든 분야
     * @return 큰 분야 가나다순(국가전문자격은 맨 끝), 그 안에서 작은 분야 가나다순, 그 안에서 종목명 가나다순
     */
    public static List<Group> build(List<Cert> all, Set<String> mine, String compactQuery, String group) {
        Map<String, Map<String, List<Item>>> tree = new TreeMap<>(groupOrder());
        for (Cert cert : all) {
            String groupName = groupNameOf(cert);
            if (group != null && !group.equals(groupName)) {
                continue;
            }
            if (compactQuery != null && !CertRules.nameMatches(cert.name(), compactQuery)) {
                continue;
            }
            // 국가전문자격은 작은 분야가 없어서 빈 이름 하나로 모은다
            String subName = cert.field() == null ? "" : cert.field();
            // computeIfAbsent의 람다는 키를 쓰지 않아 Eclipse가 경고를 내므로 get과 put으로 쓴다 (HomeView와 같다)
            Map<String, List<Item>> subs = tree.get(groupName);
            if (subs == null) {
                subs = new TreeMap<>(KOREAN);
                tree.put(groupName, subs);
            }
            List<Item> items = subs.get(subName);
            if (items == null) {
                items = new ArrayList<>();
                subs.put(subName, items);
            }
            items.add(new Item(cert, mine.contains(cert.jmCd())));
        }
        List<Group> groups = new ArrayList<>();
        for (Map.Entry<String, Map<String, List<Item>>> g : tree.entrySet()) {
            List<SubGroup> subs = new ArrayList<>();
            int count = 0;
            for (Map.Entry<String, List<Item>> s : g.getValue().entrySet()) {
                List<Item> items = new ArrayList<>(s.getValue());
                items.sort(Comparator.comparing((Item i) -> i.cert().name(), KOREAN));
                subs.add(new SubGroup(s.getKey().isEmpty() ? null : s.getKey(), List.copyOf(items)));
                count += items.size();
            }
            groups.add(new Group(g.getKey(), count, List.copyOf(subs)));
        }
        return List.copyOf(groups);
    }

    /** 묶음 안의 종목을 화면 순서대로 한 줄로 편다 (REST API의 items). */
    public static List<Item> flatten(List<Group> groups) {
        List<Item> items = new ArrayList<>();
        for (Group g : groups) {
            for (SubGroup s : g.subGroups()) {
                items.addAll(s.items());
            }
        }
        return items;
    }

    /** 큰 분야 가나다순, 국가전문자격은 맨 끝. */
    private static Comparator<String> groupOrder() {
        return Comparator.comparing((String name) -> name.equals(PROFESSIONAL)).thenComparing(KOREAN);
    }
}
