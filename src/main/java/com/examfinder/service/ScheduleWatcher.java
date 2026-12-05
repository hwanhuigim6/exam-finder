package com.examfinder.service;

import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.KoreaTime;
import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.WatchDao;
import com.examfinder.external.ExternalApiException;
import com.examfinder.external.ExternalApiException.Kind;
import com.examfinder.external.QualExamClient;
import com.examfinder.model.Cert;
import com.examfinder.model.WatchState;

/**
 * 하루 1번 새 일정 확인 (PLAN.md 6.5). API에는 새 일정이 들어왔다고 알려 주는 기능이 없어서 서버가 직접 물어본다.
 *
 * 자격구분(T, S) × 연도(올해, 내년)의 전체 건수를 받아 지난번과 비교하고,
 * 바뀐 자격구분·연도에 대해서만 사람들이 담은 자격증의 일정을 새로 받는다.
 * 타이머(StartupListener)가 1시간마다 runOnce를 부르지만, 성공한 지 24시간이 안 되었으면 DB만 읽고 끝난다.
 * 그래서 서버를 여러 번 다시 켜도 외부 API는 하루 1번만 부른다.
 */
public class ScheduleWatcher {

    private static final Logger LOG = Logger.getLogger(ScheduleWatcher.class.getName());

    static final Duration CHECK_EVERY = Duration.ofHours(24);

    /**
     * 실패한 뒤 이만큼은 다시 부르지 않는다. 서버를 자주 다시 켜도 실패한 호출을 되풀이하지 않게 하려고.
     * 1시간이 아니라 50분인 이유: 타이머가 1시간 간격이라, 1시간으로 두면 몇 초 차이로 건너뛰어 2시간 뒤가 될 수 있다.
     */
    static final Duration WAIT_AFTER_FAILURE = Duration.ofMinutes(50);

    private static final List<String> QUALGB_CODES = List.of("T", "S");

    private final WatchDao watchDao;
    private final GoalDao goalDao;
    private final ScheduleService scheduleService;
    private final QualExamClient client;

    public ScheduleWatcher(WatchDao watchDao, GoalDao goalDao, ScheduleService scheduleService,
            QualExamClient client) {
        this.watchDao = watchDao;
        this.goalDao = goalDao;
        this.scheduleService = scheduleService;
        this.client = client;
    }

    /** 확인할 때가 되었나: 성공한 지 24시간이 지났고, 방금(50분 안에) 실패하지도 않았으면. */
    static boolean needsCheck(WatchState state, LocalDateTime now) {
        if (state == null) {
            return true;
        }
        if (state.checkedAt() != null && now.isBefore(state.checkedAt().plus(CHECK_EVERY))) {
            return false;
        }
        boolean failedRecently = state.lastError() != null
                && now.isBefore(state.lastAttemptAt().plus(WAIT_AFTER_FAILURE));
        return !failedRecently;
    }

    /** 건수가 바뀌었나. 처음 확인하면(저장된 건수 없음) 바뀐 것으로 본다. 건수가 같고 날짜만 고쳐진 경우는 놓친다 (한계). */
    static boolean changed(WatchState state, int newCount) {
        return state == null || state.totalCount() == null || state.totalCount() != newCount;
    }

    /**
     * 타이머가 부른다. 예외를 밖으로 던지면 타이머가 멈추므로 모두 여기서 잡아 로그에 남긴다.
     */
    public void runOnce() {
        try {
            for (String qualgbCd : QUALGB_CODES) {
                for (int year : ScheduleService.yearsToShow()) {
                    if (serverStopping()) {
                        return;
                    }
                    checkOne(qualgbCd, year);
                }
            }
        } catch (MissingConfigException e) {
            LOG.warning("새 일정 확인을 건너뜀: " + e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "새 일정 확인 중 DB 오류. 1시간 뒤 다시 시도", e);
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "새 일정 확인 중 처리하지 못한 오류. 1시간 뒤 다시 시도", e);
        }
    }

    private void checkOne(String qualgbCd, int year) throws SQLException {
        WatchState state = watchDao.find(qualgbCd, year).orElse(null);
        LocalDateTime now = KoreaTime.now();
        if (!needsCheck(state, now)) {
            return;
        }
        int count;
        try {
            count = client.totalCount(year, qualgbCd);
        } catch (ExternalApiException e) {
            if (serverStopping()) {
                return;
            }
            LOG.warning("새 일정 확인 실패 " + qualgbCd + " " + year + " " + e.kind() + ": " + e.getMessage());
            watchDao.saveFailure(qualgbCd, year, e.kind().name(), now);
            return;
        }
        if (!changed(state, count)) {
            LOG.info("일정 건수 그대로 " + qualgbCd + " " + year + ": " + count);
            watchDao.saveSuccess(qualgbCd, year, count, now);
            return;
        }
        Kind refreshError = refreshAddedCerts(qualgbCd, year, state, count);
        if (serverStopping()) {
            return;
        }
        if (refreshError != null) {
            // 건수를 저장하지 않아야 다음에 다시 바뀐 것으로 보고 받지 못한 자격증을 다시 받는다
            watchDao.saveFailure(qualgbCd, year, refreshError.name(), now);
            return;
        }
        watchDao.saveSuccess(qualgbCd, year, count, now);
    }

    /** @return 한 자격증이라도 받지 못했으면 그 실패 종류, 모두 받았으면 null */
    private Kind refreshAddedCerts(String qualgbCd, int year, WatchState state, int count) throws SQLException {
        List<Cert> certs = goalDao.addedByAnyone(qualgbCd);
        String before = state == null || state.totalCount() == null ? "처음" : String.valueOf(state.totalCount());
        LOG.info("일정 건수 바뀜 " + qualgbCd + " " + year + ": " + before + " → " + count
                + ". 담긴 자격증 " + certs.size() + "개의 일정을 새로 받음");
        Kind firstError = null;
        for (Cert cert : certs) {
            ScheduleService.YearResult result = scheduleService.refreshYear(cert, year, FetchPolicy.Mode.WATCHER);
            if (result.status() == ScheduleService.Status.FAILED && firstError == null) {
                firstError = result.error();
            }
        }
        return firstError;
    }

    /**
     * 서버가 멈출 때 StartupListener가 이 스레드를 끊는다(interrupt). 그때 생긴 실패는 API 탓이 아니므로 기록하지 않는다.
     * 기록하면 다음에 켰을 때 50분 동안 확인을 건너뛴다.
     */
    private static boolean serverStopping() {
        return Thread.currentThread().isInterrupted();
    }
}
