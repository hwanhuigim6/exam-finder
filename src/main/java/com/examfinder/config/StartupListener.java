package com.examfinder.config;

import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.dao.GoalDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.dao.WatchDao;
import com.examfinder.external.QualExamClient;
import com.examfinder.service.ScheduleService;
import com.examfinder.service.ScheduleWatcher;
import com.mysql.cj.jdbc.AbandonedConnectionCleanupThread;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/**
 * 앱 시작: 요청·응답 문자 인코딩을 UTF-8로 정하고, 빠진 설정의 이름만 로그에 남긴다 (값은 출력하지 않음).
 * 인증키가 있으면 하루 1번 새 일정 확인(PLAN.md 6.5)의 타이머를 켠다.
 * 앱 종료: 타이머를 끄고, 이 앱이 등록한 JDBC 드라이버를 해제한다. 하지 않으면 Tomcat이 재배포 때 메모리 누수 경고를 낸다.
 */
@WebListener
public class StartupListener implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(StartupListener.class.getName());

    /** 켜지자마자 부르지 않고 조금 기다린다. 서버가 다 켜지기 전에 DB와 외부 API를 부르지 않게 하려고. */
    private static final long WATCH_FIRST_DELAY_SECONDS = 10;
    /** 1시간마다 깨어난다. 실제로 외부 API를 부르는 것은 24시간에 한 번이다 (ScheduleWatcher). */
    private static final long WATCH_EVERY_SECONDS = 60 * 60;

    private ScheduledExecutorService watchTimer;
    private QualExamClient watchClient;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        // 한글 입력과 출력이 깨지지 않게 한다. web.xml에 적으면 Eclipse가 읽지 못해 오류 창을 띄운다.
        ServletContext app = event.getServletContext();
        app.setRequestCharacterEncoding("UTF-8");
        app.setResponseCharacterEncoding("UTF-8");

        logMissingSettings();
        startScheduleWatcher();
    }

    private static void logMissingSettings() {
        List<AppConfig.Setting> missing = AppConfig.missing();
        if (missing.isEmpty()) {
            LOG.info("설정 확인 완료");
            return;
        }
        for (AppConfig.Setting setting : missing) {
            LOG.warning("설정 없음: " + setting.label() + " (" + setting.envName() + " 또는 app.properties의 "
                    + setting.propertyKey() + ")");
        }
    }

    /** 키가 없으면 켜지 않는다. 교수님 PC에서 한 시간마다 실패 기록이 쌓이지 않게 하려고 (PLAN.md 6.5). */
    private void startScheduleWatcher() {
        if (AppConfig.get(AppConfig.Setting.API_KEY).isEmpty()) {
            LOG.info("인증키가 없어 하루 1번 새 일정 확인을 켜지 않습니다");
            return;
        }
        watchClient = new QualExamClient();
        ScheduleWatcher watcher = new ScheduleWatcher(new WatchDao(), new GoalDao(),
                new ScheduleService(new ScheduleDao(), watchClient), watchClient);
        watchTimer = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "schedule-watcher");
            // 이 스레드 때문에 Tomcat이 멈추지 못하는 일이 없게 한다
            thread.setDaemon(true);
            return thread;
        });
        // 앞의 확인이 끝난 뒤부터 1시간을 센다 (FixedRate와 달리 확인이 길어져도 겹치지 않는다)
        watchTimer.scheduleWithFixedDelay(watcher::runOnce, WATCH_FIRST_DELAY_SECONDS, WATCH_EVERY_SECONDS,
                TimeUnit.SECONDS);
        LOG.info("하루 1번 새 일정 확인을 켰습니다 (" + WATCH_FIRST_DELAY_SECONDS + "초 뒤 첫 확인, 이후 1시간마다 기록 확인)");
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        stopScheduleWatcher();
        deregisterDrivers();
        AbandonedConnectionCleanupThread.checkedShutdown();
    }

    private void stopScheduleWatcher() {
        if (watchTimer == null) {
            return;
        }
        watchTimer.shutdownNow();
        try {
            if (!watchTimer.awaitTermination(20, TimeUnit.SECONDS)) {
                LOG.warning("새 일정 확인이 20초 안에 끝나지 않았습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        watchClient.close();
    }

    private static void deregisterDrivers() {
        ClassLoader appLoader = Thread.currentThread().getContextClassLoader();
        Enumeration<Driver> drivers = DriverManager.getDrivers();
        while (drivers.hasMoreElements()) {
            Driver driver = drivers.nextElement();
            if (driver.getClass().getClassLoader() != appLoader) {
                continue;
            }
            try {
                DriverManager.deregisterDriver(driver);
            } catch (SQLException e) {
                LOG.log(Level.WARNING, "JDBC 드라이버 해제 실패", e);
            }
        }
    }
}
