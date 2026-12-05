package com.examfinder.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.examfinder.external.ExternalApiException.Kind;
import com.examfinder.model.FetchState;
import com.examfinder.service.StoredSchedules;

/**
 * 자격증 일정표의 한 해를 화면 글자로 바꾼 것 (PLAN.md 4장 "상태별로 보여 줄 것").
 * 받지 못한 해를 "시험 없음"처럼 보이게 하지 않는 것이 이 클래스의 일이다.
 *
 * @param state ok(받은 일정), not-announced(공고 전), stale(새로 받지 못해 예전 것), failed(받은 것이 없음),
 *              pending(아직 받지 않음, 화면이 곧 받음). CSS 이름에 쓴다
 * @param headline 눈에 띄게 보여 줄 한 줄. ok이면 null
 * @param detail 받은 시각 등 작은 글씨. 없으면 null
 * @param problem 받지 못한 까닭. 문제가 없으면 null
 * @param canRetry [다시 시도]를 보여 줄까. 받기에 실패했고 인증키가 있을 때만
 * @param needsRefresh 화면을 연 뒤 app.js가 새로 받아야 하는가. 인증키가 없으면 false
 */
public record ScheduleYearView(int year, String state, String headline, String detail, String problem,
        boolean canRetry, boolean needsRefresh, List<StageView> stages) {

    private static final DateTimeFormatter SAME_YEAR = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN);
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm", Locale.KOREAN);

    /**
     * @param keyConfigured 이 서버에 인증키가 있나. 없으면 새로 받을 수 없으므로 "확인하는 중"이나 [다시 시도]를 보여 주지 않는다
     * @param today 받은 시각에 연도를 붙일지 정할 때 쓴다
     */
    public static ScheduleYearView of(StoredSchedules.Year y, boolean keyConfigured, LocalDate today) {
        List<StageView> stages = y.stages().stream().map(s -> StageView.of(s, today)).toList();
        boolean needsRefresh = keyConfigured && y.needsRefresh();
        FetchState f = y.fetch();
        int year = y.year();

        if (f == null) {
            return keyConfigured
                    ? new ScheduleYearView(year, "pending", "일정을 확인하는 중입니다", null, null, false, needsRefresh, stages)
                    : new ScheduleYearView(year, "failed", "일정을 받지 못했습니다", null,
                            "이 서버에 공공데이터포털 인증키가 설정되지 않아 새 일정을 받을 수 없습니다.", false, false, stages);
        }
        if (!f.lastAttemptFailed()) {
            String fetchedAt = timeText(f.succeededAt(), today);
            // "공고되지 않았다"고 쓰지 않는다: 큐넷 공고가 공공데이터포털보다 먼저일 수 있어, 아는 것은 "받은 자료에 없다"뿐이다.
            // 하루 1번 확인(ScheduleWatcher)은 인증키가 있을 때만 돈다
            String checked = (keyConfigured ? "하루에 한 번 확인합니다 · " : "") + "마지막 확인: " + fetchedAt;
            return stages.isEmpty()
                    ? new ScheduleYearView(year, "not-announced", year + "년 일정이 아직 없습니다", checked, null, false,
                            needsRefresh, stages)
                    : new ScheduleYearView(year, "ok", null, fetchedAt + "에 받은 일정입니다", null, false, needsRefresh,
                            stages);
        }

        String problem = Kind.fromStored(f.lastError()).userMessage();
        if (!f.everSucceeded()) {
            // 시도한 시각을 보여 주어야 [다시 시도]를 누른 뒤 같은 문장이 나와도 다시 시도했다는 것을 알 수 있다
            return new ScheduleYearView(year, "failed", "일정을 받지 못했습니다",
                    "마지막 시도: " + timeText(f.lastAttemptAt(), today), problem, keyConfigured, needsRefresh, stages);
        }
        String fetchedAt = timeText(f.succeededAt(), today);
        return stages.isEmpty()
                ? new ScheduleYearView(year, "stale", "새 일정을 확인하지 못했습니다",
                        fetchedAt + "에 확인했을 때는 " + year + "년 일정이 아직 없었습니다.", problem, keyConfigured,
                        needsRefresh, stages)
                : new ScheduleYearView(year, "stale", "새 일정을 받지 못했습니다", fetchedAt + "에 받은 일정을 보여 줍니다.",
                        problem, keyConfigured, needsRefresh, stages);
    }

    static String timeText(LocalDateTime time, LocalDate today) {
        return (time.getYear() == today.getYear() ? SAME_YEAR : OTHER_YEAR).format(time);
    }
}
