package com.examfinder.service;

import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.KoreaTime;
import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.NamedLock;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.dao.ScheduleDao.FillTarget;
import com.examfinder.external.ExternalApiException.Kind;

/**
 * 모든 자격증의 일정을 나눠 받는다 (PLAN.md 12장 결정 8).
 *
 * 비는 기간으로 자격증을 거르려면 613종목 모두의 일정이 DB에 있어야 한다. 그런데 일정 API의 응답에는 종목코드가 없어서
 * 종목마다 따로 불러야 하고(613종목 × 2년 ≈ 1,226번), 개발계정은 하루 1,000번까지라 한 번에 다 받지 못한다.
 * 그래서 타이머(StartupListener)가 1시간마다 runOnce를 부르면 100개씩, 하루 700개까지 받는다.
 * 한 번도 받지 않은 것부터 받고, 다 받은 뒤에는 받은 지 오래된 것부터 다시 받는다 (이틀쯤에 한 바퀴).
 */
public class ScheduleFiller {

    private static final Logger LOG = Logger.getLogger(ScheduleFiller.class.getName());

    /**
     * 하루 1,000번 중 나눠 받기에 쓰는 몫. 남는 300번은 담기, [다시 시도], 하루 1번 확인에 남긴다.
     * 오늘 부른 수는 exam_fetch의 마지막 시도 시각으로 세므로, 누가 불렀든 함께 센다 (ScheduleDao.countAttemptedSince).
     */
    public static final int DAILY_BUDGET = 700;

    /** 한 차례(1시간마다)에 받는 최대 수. 하루 몫을 7시간쯤에 나눠 쓴다. */
    public static final int PER_RUN = 100;

    /** 받은 지 이만큼 지나야 다시 받는다. 화면에서 새로 받는 기준(FetchPolicy)과 같게 둔다. */
    static final Duration STALE_AFTER = FetchPolicy.FRESH_FOR;

    /**
     * 시도한 지(성공이든 실패든) 이만큼 지나야 다시 시도한다. 실패한 것을 차례마다 되풀이하지 않게 한다.
     * 1시간이 아니라 50분인 이유: 타이머가 1시간 간격이라, 1시간으로 두면 몇 초 차이로 건너뛰어 2시간 뒤가 될 수 있다.
     */
    static final Duration RETRY_AFTER = Duration.ofMinutes(50);

    /** 외부 API를 쉬지 않고 잇달아 부르지 않게 한 번 부를 때마다 쉰다 [가정: 1초면 충분]. */
    private static final Duration PAUSE = Duration.ofSeconds(1);

    /** 이만큼 잇달아 실패하면 이번 차례를 멈춘다. API가 멈췄을 때 시간 초과(15초)를 100번 기다리지 않게. */
    static final int MAX_FAILURES_IN_A_ROW = 3;

    /** GET_LOCK 이름. MySQL 서버 전체에서 하나라서 앱 이름을 붙인다. */
    private static final String LOCK_NAME = "exam_finder.schedule_filler";

    private final ScheduleDao scheduleDao;
    private final ScheduleService scheduleService;

    /** 하루 호출 한도를 넘었다고 들은 날. 그날은 더 부르지 않는다. 한도는 자정(한국 시간)에 다시 찬다 [가정]. */
    private LocalDate quotaExceededOn;

    public ScheduleFiller(ScheduleDao scheduleDao, ScheduleService scheduleService) {
        this.scheduleDao = scheduleDao;
        this.scheduleService = scheduleService;
    }

    /** 이번 차례에 받을 수: 하루 몫에서 오늘 이미 부른 수를 빼고, 한 차례 최대 수를 넘지 않게. */
    static int batchSize(int attemptedToday) {
        return Math.max(0, Math.min(PER_RUN, DAILY_BUDGET - attemptedToday));
    }

    /** 이 실패 뒤에 이번 차례를 멈출까. 한도 초과와 인증키 문제는 다음 것도 똑같이 실패하므로 바로 멈춘다. */
    static boolean stopsRun(Kind kind, int failuresInARow) {
        return kind == Kind.QUOTA_EXCEEDED || kind == Kind.KEY_REJECTED || failuresInARow >= MAX_FAILURES_IN_A_ROW;
    }

    /** 타이머가 부른다. 예외를 밖으로 던지면 타이머가 멈추므로 모두 여기서 잡아 로그에 남긴다. */
    public void runOnce() {
        LocalDate today = KoreaTime.today();
        if (today.equals(quotaExceededOn)) {
            return;
        }
        try {
            NamedLock lock = NamedLock.tryAcquire(LOCK_NAME).orElse(null);
            if (lock == null) {
                LOG.info("나눠 받기를 건너뜀: 같은 DB를 쓰는 다른 서버가 받는 중");
                return;
            }
            try {
                fill(today);
            } finally {
                lock.close();
            }
        } catch (MissingConfigException e) {
            LOG.warning("나눠 받기를 건너뜀: " + e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "나눠 받기 중 DB 오류. 1시간 뒤 다시 시도", e);
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "나눠 받기 중 처리하지 못한 오류. 1시간 뒤 다시 시도", e);
        }
    }

    private void fill(LocalDate today) throws SQLException {
        int attemptedToday = scheduleDao.countAttemptedSince(today.atStartOfDay());
        int size = batchSize(attemptedToday);
        if (size == 0) {
            LOG.info("나눠 받기: 오늘 몫(" + DAILY_BUDGET + ")을 다 써서 내일 이어 받음");
            return;
        }
        LocalDateTime now = KoreaTime.now();
        List<Integer> years = ScheduleService.yearsToShow();
        List<FillTarget> targets = scheduleDao.fillTargets(years, now.minus(STALE_AFTER), now.minus(RETRY_AFTER), size);
        if (targets.isEmpty()) {
            return;
        }
        int received = 0;
        int failed = 0;
        int failuresInARow = 0;
        for (FillTarget target : targets) {
            if (serverStopping()) {
                return;
            }
            ScheduleService.YearResult result = scheduleService.refreshYear(target.cert(), target.year(),
                    FetchPolicy.Mode.FILLER);
            if (result.status() == ScheduleService.Status.FAILED) {
                failed++;
                failuresInARow++;
                if (result.error() == Kind.QUOTA_EXCEEDED) {
                    quotaExceededOn = today;
                }
                if (stopsRun(result.error(), failuresInARow)) {
                    LOG.warning("나눠 받기를 이번 차례에서 멈춤: " + result.error());
                    break;
                }
            } else {
                received++;
                failuresInARow = 0;
            }
            if (!pause()) {
                return;
            }
        }
        LOG.info("나눠 받기: 이번 차례 " + received + "개 받음, " + failed + "개 실패. 아직 한 번도 받지 못한 자격증·연도 "
                + scheduleDao.countNeverReceived(years) + "개");
    }

    /** @return 서버가 멈추는 중이라 쉬다가 끊겼으면 false */
    private static boolean pause() {
        try {
            Thread.sleep(PAUSE);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** 서버가 멈출 때 StartupListener가 이 스레드를 끊는다(interrupt). */
    private static boolean serverStopping() {
        return Thread.currentThread().isInterrupted();
    }
}
