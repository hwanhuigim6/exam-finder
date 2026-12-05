package com.examfinder.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import com.examfinder.model.DateRange;

/**
 * 시험 단계 하나의 원서접수 상태 (PLAN.md 6.2). DB와 화면 없이 시험할 수 있다.
 * 접수 기간이 여러 개면(빈자리 추가접수) 합치지 않고 각각 본다. 합치면 두 기간 사이의 접수할 수 없는 날을
 * 접수 중이라고 잘못 보여 주게 된다.
 */
public final class RegistrationStatus {

    /** 화면에 보여 주는 순서대로 둔다. */
    public enum Kind {
        /** 오늘이 접수 기간 안 */
        OPEN,
        /**
         * 오늘이 합쳐서 온 접수 기간 안. API가 정기 접수 시작부터 빈자리 추가접수 끝까지를 한 기간으로 주어서
         * 정기 접수가 이미 끝났을 수 있다 [확인: PLAN.md 7.1의 8번, 6.2의 12.6 결정]
         */
        MAYBE_OPEN,
        /** 앞으로 시작할 접수 기간이 있음 */
        UPCOMING,
        /** 접수 날짜가 없음 */
        UNKNOWN,
        /** 모든 접수 기간이 지남 */
        CLOSED
    }

    /**
     * @param date OPEN·MAYBE_OPEN이면 마감일(API에 끝 날짜가 없으면 null), UPCOMING이면 다음 접수 시작일, 그 밖에는 null
     */
    public record Result(Kind kind, LocalDate date) {

        /** 급한 정도. 접수 중과 접수 중일 수 있음은 같은 무리로 마감이 가까운 순서로 섞는다 (PLAN.md 6.2). */
        int urgency() {
            return switch (kind) {
                case OPEN, MAYBE_OPEN -> 0;
                case UPCOMING -> 1;
                case UNKNOWN -> 2;
                case CLOSED -> 3;
            };
        }
    }

    /** 급한 무리 순서, 같은 무리 안에서는 마감일이나 시작일이 가까운 순서. 날짜를 모르면 뒤로. */
    public static final Comparator<Result> MOST_URGENT_FIRST = Comparator
            .comparingInt(Result::urgency)
            .thenComparing(Result::date, Comparator.nullsLast(Comparator.naturalOrder()));

    private RegistrationStatus() {
    }

    /**
     * @param registrations 접수 기간들 (날짜 순서). 시작일이 빈 기간은 날짜를 모르는 것으로 본다
     * @param merged API가 정기 접수와 빈자리 추가접수를 한 기간으로 준 단계인가 (ExamStage.registrationMerged)
     * @param today 한국 시간의 오늘
     */
    public static Result of(List<DateRange> registrations, boolean merged, LocalDate today) {
        List<DateRange> known = registrations.stream().filter(r -> r.start() != null).toList();
        if (known.isEmpty()) {
            return new Result(Kind.UNKNOWN, null);
        }
        for (DateRange r : known) {
            if (contains(r, today)) {
                return new Result(merged ? Kind.MAYBE_OPEN : Kind.OPEN, r.end());
            }
        }
        return known.stream()
                .map(DateRange::start)
                .filter(start -> start.isAfter(today))
                .min(Comparator.naturalOrder())
                .map(nextStart -> new Result(Kind.UPCOMING, nextStart))
                .orElse(new Result(Kind.CLOSED, null));
    }

    /**
     * 첫날과 마지막 날을 포함한다. 끝 날짜가 없으면 시작한 뒤로는 계속 접수 중으로 본다.
     * 마감을 모르는데 끝났다고 하면 아직 접수할 수 있는 시험을 놓치게 하기 때문이다. 화면에는 "마감일 미정"으로 쓴다.
     */
    private static boolean contains(DateRange r, LocalDate day) {
        return !day.isBefore(r.start()) && (r.end() == null || !day.isAfter(r.end()));
    }
}
