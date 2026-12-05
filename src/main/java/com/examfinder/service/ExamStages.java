package com.examfinder.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.examfinder.model.DateRange;
import com.examfinder.model.ExamSchedule;
import com.examfinder.model.ExamStage;

/**
 * API 행을 시험 단계로 바꾼다 (PLAN.md 6.1). 규칙이 자격구분마다 다르다 [확인: PLAN.md 7.1].
 * - 국가기술자격(T): 한 행이 한 회차의 필기와 실기. 필기 칸 → "필기", 실기 칸 → "실기". 날짜가 모두 빈 칸은 만들지 않는다.
 * - 국가전문자격(S): 한 행이 한 차수. 필기 칸만 쓰고, 단계 이름은 description의 차수 ("37회 2차" → "2차").
 * 같은 연도·회차·단계의 행이 여럿이면 한 단계로 묶고 접수 기간만 여러 개로 둔다 (기술자격의 추가접수).
 * DB와 화면 없이 시험할 수 있다.
 */
public final class ExamStages {

    private static final Logger LOG = Logger.getLogger(ExamStages.class.getName());

    /** "전문자격 (2026년도 37회 2차)"에서 "2차"를 꺼낸다. 회차 숫자 뒤, 닫는 괄호 앞. */
    private static final Pattern PROFESSIONAL_STAGE = Pattern.compile("\\d+회\\s*([^)]+?)\\s*\\)\\s*$");

    static final String UNKNOWN_STAGE = "시험";

    private ExamStages() {
    }

    /** @param qualgbCd 자격구분 (T 또는 S). 응답 행에도 있지만 저장하지 않으므로 자격증 정보에서 받는다 */
    public static List<ExamStage> from(List<ExamSchedule> rows, String qualgbCd) {
        Map<String, Builder> stages = new LinkedHashMap<>();
        for (ExamSchedule row : rows) {
            // 접수 기간: 기술자격 필기는 정기와 빈자리 추가접수가 다른 행으로 오지만, 기술자격 실기와 전문자격은
            // 정기 접수 시작부터 빈자리 추가접수 끝까지가 한 기간으로 온다 [확인: PLAN.md 7.1의 8번]
            if ("S".equals(qualgbCd)) {
                add(stages, row, professionalStageName(row.description()), false, true,
                        row.docRegStart(), row.docRegEnd(), row.docExamStart(), row.docExamEnd(), row.docPass());
                continue;
            }
            if (row.hasWrittenDates()) {
                add(stages, row, "필기", false, false,
                        row.docRegStart(), row.docRegEnd(), row.docExamStart(), row.docExamEnd(), row.docPass());
            }
            if (row.hasPracticalDates()) {
                add(stages, row, "실기", true, true,
                        row.pracRegStart(), row.pracRegEnd(), row.pracExamStart(), row.pracExamEnd(), row.pracPass());
            }
        }
        return stages.values().stream().map(Builder::build).sorted(ORDER).toList();
    }

    /** 연도 → 시험 시작일(빈 것은 뒤로) → 회차 → 접수 시작일 → 이름. 같은 날 보는 1차와 2차는 이름 순서가 된다. */
    private static final Comparator<ExamStage> ORDER = Comparator
            .comparingInt(ExamStage::year)
            .thenComparing(s -> s.exam().start(), Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingInt(ExamStage::round)
            .thenComparing(ExamStages::firstRegistrationStart, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ExamStage::name);

    static String professionalStageName(String description) {
        Matcher m = PROFESSIONAL_STAGE.matcher(description == null ? "" : description);
        if (m.find()) {
            return m.group(1);
        }
        LOG.warning("전문자격 차수 이름을 읽지 못함: " + description);
        return UNKNOWN_STAGE;
    }

    private static void add(Map<String, Builder> stages, ExamSchedule row, String name, boolean practical,
            boolean registrationMerged, LocalDate regStart, LocalDate regEnd, LocalDate examStart, LocalDate examEnd,
            LocalDate announce) {
        String key = row.implYear() + "/" + row.implSeq() + "/" + name;
        // 같은 단계의 둘째 행은 접수 기간만 다르다 [확인: PLAN.md 7.1의 5번]. 시험 기간과 발표일은 첫 행 것을 쓴다.
        Builder b = stages.get(key);
        if (b == null) {
            b = new Builder(row.implYear(), row.implSeq(), name, practical, registrationMerged,
                    new DateRange(examStart, examEnd), announce);
            stages.put(key, b);
        }
        DateRange registration = new DateRange(regStart, regEnd);
        if (!registration.isEmpty() && !b.registrations.contains(registration)) {
            b.registrations.add(registration);
        }
    }

    private static LocalDate firstRegistrationStart(ExamStage s) {
        return s.registrations().isEmpty() ? null : s.registrations().get(0).start();
    }

    private static final class Builder {
        private final int year;
        private final int round;
        private final String name;
        private final boolean practical;
        private final boolean registrationMerged;
        private final DateRange exam;
        private final LocalDate announce;
        private final List<DateRange> registrations = new ArrayList<>();

        Builder(int year, int round, String name, boolean practical, boolean registrationMerged, DateRange exam,
                LocalDate announce) {
            this.year = year;
            this.round = round;
            this.name = name;
            this.practical = practical;
            this.registrationMerged = registrationMerged;
            this.exam = exam;
            this.announce = announce;
        }

        ExamStage build() {
            List<DateRange> sorted = registrations.stream()
                    .sorted(Comparator.comparing(DateRange::start, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
            return new ExamStage(year, round, name, practical, sorted, registrationMerged, exam, announce);
        }
    }
}
