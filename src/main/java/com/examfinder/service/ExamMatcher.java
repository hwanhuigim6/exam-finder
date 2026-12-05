package com.examfinder.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.model.ExamStage;
import com.examfinder.model.FreePeriod;

/**
 * 비는 기간과 시험 기간이 겹치는지 판정한다 (PLAN.md 6.1). DB와 화면 없이 시험할 수 있다.
 * API는 사람마다의 시험일이 아니라 시험 기간을 주므로 "응시할 수 있다"가 아니라 "겹친다"를 판정한다.
 */
public final class ExamMatcher {

    public enum OverlapType {
        /** 남은 시험 기간 내내 비어 있음 */
        FULL,
        /** 하루 이상 겹침 */
        PARTIAL
    }

    /**
     * 서로 겹치거나 이어지는 비는 기간을 하나로 합친 것. 날짜는 사용자가 넣은 그대로다 (지난 날을 잘라 내지 않는다).
     *
     * @param names 합친 기간들의 이름. 넣은 순서(시작일 순서)이고 같은 이름은 한 번만
     */
    public record FreeSpan(LocalDate start, LocalDate end, List<String> names) {
    }

    /** 겹치는 부분 하나. 시험 기간이 떨어진 두 비는 기간에 걸치면 둘이 된다. */
    public record Part(LocalDate start, LocalDate end, long days, FreeSpan span) {
    }

    /** @param days 모든 부분의 날 수 합 */
    public record Overlap(OverlapType type, long days, List<Part> parts) {
    }

    /**
     * 첫 화면의 결과 한 줄: 비는 기간과 겹치는 시험 단계 하나.
     *
     * @param fetchedAt 이 일정을 받은 때 (FetchState.succeededAt)
     */
    public record Match(Cert cert, ExamStage stage, Overlap overlap, RegistrationStatus.Result registration,
            LocalDateTime fetchedAt) {
    }

    /** 접수가 급한 순서, 같으면 시험이 빠른 순서 (PLAN.md 6.2). 나머지는 늘 같은 순서로 보이게 하려는 것이다. */
    private static final Comparator<Match> ORDER = Comparator
            .comparing(Match::registration, RegistrationStatus.MOST_URGENT_FIRST)
            .thenComparing(m -> m.stage().exam().start())
            .thenComparing(m -> m.cert().name())
            .thenComparingInt(m -> m.stage().year())
            .thenComparingInt(m -> m.stage().round())
            .thenComparing(m -> m.stage().name());

    private ExamMatcher() {
    }

    /**
     * 담은 자격증의 모든 시험 단계를 비는 기간과 견주어, 겹치는 것만 급한 순서로 돌려준다.
     *
     * @param today 한국 시간의 오늘. 지난 날은 겹치는 날로 세지 않는다
     */
    public static List<Match> match(List<StoredSchedules.CertSchedule> certs, List<FreePeriod> periods, LocalDate today) {
        List<FreeSpan> spans = freeSpans(periods, today);
        List<Match> matches = new ArrayList<>();
        for (StoredSchedules.CertSchedule cert : certs) {
            for (StoredSchedules.Year year : cert.years()) {
                LocalDateTime fetchedAt = year.fetch() == null ? null : year.fetch().succeededAt();
                for (ExamStage stage : year.stages()) {
                    overlap(stage.exam(), spans, today).ifPresent(overlap -> matches.add(new Match(cert.cert(), stage,
                            overlap, RegistrationStatus.of(stage.registrations(), stage.registrationMerged(), today),
                            fetchedAt)));
                }
            }
        }
        matches.sort(ORDER);
        return matches;
    }

    /**
     * 지난 기간을 빼고, 서로 겹치거나 이어지는(앞 기간의 다음 날에 시작하는) 기간을 하나로 합친다 (PLAN.md 6.1).
     * 이어지는 기간을 합치지 않으면 두 기간에 걸친 시험이 "일부 겹침" 두 개로 보여 "내내 비어 있음"을 놓친다.
     */
    static List<FreeSpan> freeSpans(List<FreePeriod> periods, LocalDate today) {
        List<FreePeriod> sorted = periods.stream()
                .filter(p -> !p.endDate().isBefore(today))
                .sorted(Comparator.comparing(FreePeriod::startDate).thenComparing(FreePeriod::endDate))
                .toList();
        List<FreeSpan> spans = new ArrayList<>();
        LocalDate start = null;
        LocalDate end = null;
        List<String> names = new ArrayList<>();
        for (FreePeriod p : sorted) {
            boolean joins = start != null && !p.startDate().isAfter(end.plusDays(1));
            if (!joins) {
                if (start != null) {
                    spans.add(new FreeSpan(start, end, List.copyOf(names)));
                }
                start = p.startDate();
                end = p.endDate();
                names = new ArrayList<>();
            } else if (p.endDate().isAfter(end)) {
                end = p.endDate();
            }
            if (!names.contains(p.name())) {
                names.add(p.name());
            }
        }
        if (start != null) {
            spans.add(new FreeSpan(start, end, List.copyOf(names)));
        }
        return spans;
    }

    /**
     * 시험 기간 중 오늘부터 남은 날과 비는 기간이 겹치는 부분. 겹치지 않으면 빈 값.
     * 시험 날짜가 비어 있거나(날짜 미정) 이미 끝난 시험은 판정하지 않는다 (PLAN.md 6.1 표).
     */
    static Optional<Overlap> overlap(DateRange exam, List<FreeSpan> spans, LocalDate today) {
        if (exam == null || exam.start() == null || exam.end() == null || exam.end().isBefore(today)) {
            return Optional.empty();
        }
        LocalDate from = later(exam.start(), today);
        LocalDate to = exam.end();
        if (from.isAfter(to)) {
            // 시작일이 종료일보다 뒤인 잘못된 자료
            return Optional.empty();
        }
        List<Part> parts = new ArrayList<>();
        long days = 0;
        for (FreeSpan span : spans) {
            LocalDate start = later(from, span.start());
            LocalDate end = earlier(to, span.end());
            if (!start.isAfter(end)) {
                long partDays = PeriodRules.days(start, end);
                parts.add(new Part(start, end, partDays, span));
                days += partDays;
            }
        }
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        // 합친 기간끼리는 떨어져 있으므로, 날 수가 같으면 기간 하나가 남은 시험 기간을 모두 덮은 것이다
        OverlapType type = days == PeriodRules.days(from, to) ? OverlapType.FULL : OverlapType.PARTIAL;
        return Optional.of(new Overlap(type, days, List.copyOf(parts)));
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
