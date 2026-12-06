package com.examfinder.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.ExamMatcher.Match;

/**
 * 시험 찾기의 기간 거르기 (PLAN.md 12장 결정 6): 고른 기간과 시험 기간이 겹치는 자격증을 고른다.
 * 겹침 판정은 첫 화면과 같은 ExamMatcher를 쓴다. DB와 화면 없이 테스트할 수 있다.
 * 일정을 아직 받지 못한 자격증과 공고 전인 해는 "시험 없음"과 구별되게 따로 센다 (화면에서 알린다).
 */
public final class ExamFinder {

    /** 고른 기간을 ExamMatcher에 넘길 때의 이름. 화면에는 쓰지 않는다. */
    static final String PICKED = "고른 기간";

    /** 접수가 끝난 시험은 시험이 빠른 순서, 같으면 자격증 이름 순서. */
    private static final Comparator<Match> CLOSED_ORDER = Comparator
            .comparing((Match m) -> m.stage().exam().start())
            .thenComparing(m -> m.cert().name());

    /** @param matches 접수가 끝나지 않은 겹치는 시험 (접수가 급한 순서) */
    public record Hit(Cert cert, List<Match> matches) {
    }

    /**
     * 기간에 든 한 해의 일정이 얼마나 모였나.
     *
     * @param total 견준 자격증 수
     * @param received 그 해 일정을 한 번이라도 받은 자격증 수
     * @param announced 그 해 시험이 하나라도 있는 자격증 수 (받았고 공고된 것)
     */
    public record YearCoverage(int year, int total, int received, int announced) {
    }

    /**
     * @param hits 접수가 끝나지 않은 겹치는 시험이 있는 자격증 (가장 급한 시험의 순서)
     * @param closed 접수가 끝난 겹치는 시험. 한 자격증이 hits와 closed에 함께 있을 수 있다
     * @param missingCerts 기간에 든 해의 일정을 한 번도 받지 못한 자격증 수. 이 자격증들은 결과에서 빠져 있을 수 있다
     * @param coverage 기간에 들고 일정을 받는 해마다
     * @param unsupportedYears 기간에 들었지만 일정을 받지 않는 해 (올해와 내년만 받는다)
     * @param oldestFetch 견준 일정을 받은 때 중 가장 이른 것. 받은 것이 없으면 null
     * @param newestFetch 견준 일정을 받은 때 중 가장 늦은 것. 받은 것이 없으면 null
     */
    public record Result(DateRange period, List<Hit> hits, List<Match> closed, int missingCerts,
            List<YearCoverage> coverage, List<Integer> unsupportedYears, LocalDateTime oldestFetch,
            LocalDateTime newestFetch) {
    }

    private ExamFinder() {
    }

    /**
     * @param certs 견줄 자격증과 저장된 일정 (분야·이름으로 좁힌 것)
     * @param period 고른 기간 (PeriodRules.optionalRange로 검사한 것)
     * @param shownYears 일정을 받는 해 (ScheduleService.yearsToShow)
     * @param today 한국 시간의 오늘. 지난 날은 겹치는 날로 세지 않는다
     */
    public static Result find(List<StoredSchedules.CertSchedule> certs, DateRange period, List<Integer> shownYears,
            LocalDate today) {
        FreePeriod picked = new FreePeriod(0, PICKED, period.start(), period.end());
        Map<String, Hit> hits = new LinkedHashMap<>();
        List<Match> closed = new ArrayList<>();
        for (Match m : ExamMatcher.match(certs, List.of(picked), today)) {
            if (m.registration().kind() == RegistrationStatus.Kind.CLOSED) {
                closed.add(m);
                continue;
            }
            Hit hit = hits.get(m.cert().jmCd());
            if (hit == null) {
                hit = new Hit(m.cert(), new ArrayList<>());
                hits.put(m.cert().jmCd(), hit);
            }
            hit.matches().add(m);
        }
        closed.sort(CLOSED_ORDER);

        List<Integer> years = new ArrayList<>();
        List<Integer> unsupported = new ArrayList<>();
        // 이미 지난 날은 견주지 않으므로, 오늘보다 앞에서 시작한 기간은 올해부터 본다
        int firstYear = (period.start().isBefore(today) ? today : period.start()).getYear();
        for (int y = firstYear; y <= period.end().getYear(); y++) {
            if (shownYears.contains(y)) {
                years.add(y);
            } else {
                unsupported.add(y);
            }
        }
        return new Result(period,
                hits.values().stream().map(h -> new Hit(h.cert(), List.copyOf(h.matches()))).toList(),
                List.copyOf(closed), countMissing(certs, years), coverage(certs, years), List.copyOf(unsupported),
                fetchedAt(certs, years, true), fetchedAt(certs, years, false));
    }

    /** years 중 한 해라도 한 번도 받지 못한 자격증 수. */
    static int countMissing(List<StoredSchedules.CertSchedule> certs, List<Integer> years) {
        int missing = 0;
        for (StoredSchedules.CertSchedule cert : certs) {
            boolean lacks = cert.years().stream()
                    .anyMatch(y -> years.contains(y.year()) && (y.fetch() == null || !y.fetch().everSucceeded()));
            if (lacks) {
                missing++;
            }
        }
        return missing;
    }

    static List<YearCoverage> coverage(List<StoredSchedules.CertSchedule> certs, List<Integer> years) {
        List<YearCoverage> list = new ArrayList<>();
        for (int year : years) {
            int received = 0;
            int announced = 0;
            for (StoredSchedules.CertSchedule cert : certs) {
                for (StoredSchedules.Year y : cert.years()) {
                    if (y.year() != year || y.fetch() == null || !y.fetch().everSucceeded()) {
                        continue;
                    }
                    received++;
                    if (!y.stages().isEmpty()) {
                        announced++;
                    }
                }
            }
            list.add(new YearCoverage(year, certs.size(), received, announced));
        }
        return List.copyOf(list);
    }

    /** years의 일정을 받은 때 중 가장 이른 것(oldest) 또는 가장 늦은 것. */
    private static LocalDateTime fetchedAt(List<StoredSchedules.CertSchedule> certs, List<Integer> years,
            boolean oldest) {
        LocalDateTime found = null;
        for (StoredSchedules.CertSchedule cert : certs) {
            for (StoredSchedules.Year y : cert.years()) {
                if (!years.contains(y.year()) || y.fetch() == null || !y.fetch().everSucceeded()) {
                    continue;
                }
                LocalDateTime at = y.fetch().succeededAt();
                if (found == null || (oldest ? at.isBefore(found) : at.isAfter(found))) {
                    found = at;
                }
            }
        }
        return found;
    }
}
