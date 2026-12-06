package com.examfinder.web;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.examfinder.model.Cert;
import com.examfinder.service.ExamMatcher;
import com.examfinder.service.MatchService;
import com.examfinder.service.RegistrationStatus;
import com.examfinder.service.StoredSchedules;

/**
 * 첫 화면(내 시험) 전체를 화면 글자로 바꾼 것. JSP에서는 계산하지 않고 이 값만 꺼내 쓴다.
 *
 * @param todayText 결과의 기준 날짜. 예: "12월 6일 (일)"
 * @param periodCount 앞으로의(끝나지 않은) 비는 기간 수
 * @param pastPeriodCount 이미 지난 비는 기간 수. 지난 기간은 비교하지 않는다는 것을 알릴 때 쓴다
 * @param certNames 담은 자격증 이름. 겹치는 시험이 없을 때 "확인한 자격증"으로 보여 준다
 * @param spanTexts 합친 비는 기간. 예: "겨울방학 · 2027년 2월 1일 (월) – 2월 28일 (일)"
 * @param matches 접수가 끝나지 않은 결과 (접수가 급한 순서)
 * @param closedMatches 접수가 끝난 결과. 화면에서 접어 둔다 (PLAN.md 6.2)
 * @param notices 받지 못했거나 아직 없는 일정. 결과에서 빠진 까닭을 알린다
 * @param refreshCerts 화면을 연 뒤 app.js가 새로 받아야 하는 자격증의 종목코드 (띄어쓰기로 구분)
 */
public record HomeView(String todayText, int goalCount, int periodCount, int pastPeriodCount, List<String> certNames,
        List<String> spanTexts, List<MatchView> matches, List<MatchView> closedMatches, List<ScheduleNotice> notices,
        String refreshCerts) {

    private static final DateTimeFormatter TODAY = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);
    static final String NOT_ANNOUNCED_TEXT = "일정이 아직 없습니다";
    static final String DAILY_CHECK_DETAIL = "하루에 한 번 새 일정이 들어왔는지 확인합니다.";

    /**
     * 받지 못했거나 아직 없는 일정 하나. 같은 해에 같은 까닭인 자격증은 한 알림으로 묶는다.
     *
     * @param state pending, not-announced, stale, failed (ScheduleYearView와 같은 이름. CSS 이름에 쓴다)
     * @param text 연도 뒤에 올 한 줄. 예: "일정을 받지 못했습니다"
     * @param certNames 이 알림에 해당하는 자격증 이름. 예: "한식조리기능사, 정보처리기사"
     * @param detail 작은 글씨. 없으면 null
     * @param jmCd 자격증 일정표로 이어 줄 종목코드. 여러 자격증을 묶은 알림이면 null
     * @param retryCerts [다시 시도]가 차례로 받을 종목코드 (띄어쓰기로 구분). 다시 받을 수 없는 알림이면 null
     */
    public record ScheduleNotice(String state, int year, String text, String certNames, String detail, String jmCd,
            String retryCerts) {
    }

    /** @param keyConfigured 이 서버에 인증키가 있나. 없으면 새로 받으려 하지 않는다 (ScheduleYearView) */
    public static HomeView of(MatchService.Result r, boolean keyConfigured) {
        LocalDate today = r.today();
        int pastPeriods = (int) r.periods().stream().filter(p -> p.endDate().isBefore(today)).count();
        List<MatchView> open = new ArrayList<>();
        List<MatchView> closed = new ArrayList<>();
        for (ExamMatcher.Match m : r.matches()) {
            MatchView view = MatchView.of(m, today);
            if (m.registration().kind() == RegistrationStatus.Kind.CLOSED) {
                closed.add(view);
            } else {
                open.add(view);
            }
        }
        List<String> refresh = new ArrayList<>();
        List<ScheduleNotice> notices = notices(r.schedules(), keyConfigured, today, refresh);
        return new HomeView(TODAY.format(today), r.goals().size(), r.periods().size() - pastPeriods, pastPeriods,
                r.goals().stream().map(Cert::name).toList(), spanTexts(r.spans()), open, closed, notices,
                String.join(" ", refresh));
    }

    /**
     * 자격증마다 해마다의 일정 상태를 보고, 받은 일정(ok)이 아닌 것을 알림으로 만든다.
     * 해와 상태와 문장이 같은 자격증은 한 알림으로 묶는다. 공고 전(not-announced)은 대부분의 자격증이 같고,
     * 인증키가 없는 서버에서는 받지 못한 자격증이 모두 같은 까닭이라 하나씩 쓰면 결과가 아래로 밀린다.
     * 받기 문제(pending, failed, stale)를 먼저, 공고 전을 뒤에 둔다.
     *
     * @param refresh 새로 받아야 하는 자격증의 종목코드를 여기에 더한다
     */
    static List<ScheduleNotice> notices(List<StoredSchedules.CertSchedule> schedules, boolean keyConfigured,
            LocalDate today, List<String> refresh) {
        Map<NoticeKey, List<Cert>> groups = new LinkedHashMap<>();
        for (StoredSchedules.CertSchedule cs : schedules) {
            boolean needsRefresh = false;
            for (StoredSchedules.Year y : cs.years()) {
                ScheduleYearView v = ScheduleYearView.of(y, keyConfigured, today);
                needsRefresh |= v.needsRefresh();
                if (v.state().equals("ok")) {
                    continue; // 받은 일정은 결과에 들어 있으므로 알리지 않는다
                }
                // computeIfAbsent의 람다는 키를 쓰지 않아 Eclipse가 경고를 내므로, ExamStages처럼 get과 put으로 쓴다
                NoticeKey key = NoticeKey.of(v, keyConfigured);
                List<Cert> certs = groups.get(key);
                if (certs == null) {
                    certs = new ArrayList<>();
                    groups.put(key, certs);
                }
                certs.add(cs.cert());
            }
            if (needsRefresh) {
                refresh.add(cs.cert().jmCd());
            }
        }
        List<ScheduleNotice> problems = new ArrayList<>();
        List<ScheduleNotice> notAnnounced = new ArrayList<>();
        groups.forEach((key, certs) -> {
            ScheduleNotice notice = key.toNotice(certs);
            if (key.state().equals("not-announced")) {
                notAnnounced.add(notice);
            } else {
                problems.add(notice);
            }
        });
        problems.addAll(notAnnounced);
        return problems;
    }

    /**
     * 알림 하나로 묶는 기준. 해, 상태, 문장이 모두 같은 자격증은 같은 알림에 넣는다.
     * canRetry는 상태와 인증키 유무로 정해지므로(ScheduleYearView) 묶음 안에서 모두 같다.
     */
    private record NoticeKey(String state, int year, String text, String detail, boolean canRetry) {

        static NoticeKey of(ScheduleYearView v, boolean keyConfigured) {
            if (v.state().equals("not-announced")) {
                // 일정표의 "마지막 확인: 시각"은 자격증마다 달라 묶을 수 없으므로 첫 화면에서는 빼고 확인 주기만 알린다
                return new NoticeKey(v.state(), v.year(), NOT_ANNOUNCED_TEXT, keyConfigured ? DAILY_CHECK_DETAIL : null,
                        false);
            }
            return new NoticeKey(v.state(), v.year(), withoutYear(v.headline(), v.year()),
                    joinNonNull(v.detail(), v.problem()), v.canRetry());
        }

        ScheduleNotice toNotice(List<Cert> certs) {
            String names = String.join(", ", certs.stream().map(Cert::name).toList());
            String retryCerts = canRetry ? String.join(" ", certs.stream().map(Cert::jmCd).toList()) : null;
            return new ScheduleNotice(state, year, text, names, detail, certs.size() == 1 ? certs.get(0).jmCd() : null,
                    retryCerts);
        }
    }

    /** ScheduleYearView의 한 줄 중 "2027년 일정이 …"처럼 연도로 시작하는 것이 있어, 화면에서 연도를 두 번 쓰지 않게 뗀다. */
    private static String withoutYear(String headline, int year) {
        String prefix = year + "년 ";
        return headline.startsWith(prefix) ? headline.substring(prefix.length()) : headline;
    }

    private static List<String> spanTexts(List<ExamMatcher.FreeSpan> spans) {
        return spans.stream()
                .map(s -> String.join(", ", s.names()) + " · " + PeriodView.rangeText(s.start(), s.end()))
                .toList();
    }

    private static String joinNonNull(String a, String b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : a + " " + b;
    }

    /** 지난 기간만 있는 방문자에게 "지난 기간은 비교하지 않는다"고 알린다. */
    public boolean onlyPastPeriods() {
        return periodCount == 0 && pastPeriodCount > 0;
    }
}
