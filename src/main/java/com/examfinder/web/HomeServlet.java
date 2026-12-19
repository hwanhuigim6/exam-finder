package com.examfinder.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.AppConfig;
import com.examfinder.config.KoreaTime;
import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.PeriodDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.service.MatchService;
import com.examfinder.service.StoredSchedules;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 첫 화면 "내 시험" (GET /, PLAN.md 6.3 R1). 담은 자격증의 저장된 일정을 비는 기간과 견주어 home.jsp로 넘긴다.
 * 오래되었거나 한 번도 받지 않은 일정이 있으면, 화면을 먼저 보여 준 뒤 app.js가 자격증마다 refresh를 부른다.
 * 빈 문자열 주소("")는 앱의 첫 주소(/exam-finder/)에만 맞는다 (Servlet 규칙).
 */
@WebServlet("")
public class HomeServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(HomeServlet.class.getName());

    /** [예시로 둘러보기]가 넣는 비는 기간의 이름. 담는 자격증은 home.jsp에 이름과 함께 적었다. */
    static final String SAMPLE_PERIOD_NAME = "예시 기간 (3개월)";

    private final transient MatchService service = new MatchService(new GoalDao(), new PeriodDao(),
            new StoredSchedules(new ScheduleDao()));

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String ownerId = Visitor.id(req, resp);
        boolean keyConfigured = AppConfig.get(AppConfig.Setting.API_KEY).isPresent();
        putSamplePeriod(req, KoreaTime.today());
        try {
            req.setAttribute("home", HomeView.of(service.find(ownerId), keyConfigured));
        } catch (MissingConfigException e) {
            req.setAttribute("dbError", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "첫 화면 자료를 읽지 못함", e);
            req.setAttribute("dbError", DbErrors.userMessage(e));
        }
        req.getRequestDispatcher("/WEB-INF/views/home.jsp").forward(req, resp);
    }

    /** 처음 방문한 사람의 안내에 둔 [예시로 둘러보기]가 POST /api/periods로 보낼 값. 날짜는 서버(한국 시간) 기준이다. */
    private static void putSamplePeriod(HttpServletRequest req, LocalDate today) {
        LocalDate end = samplePeriodEnd(today);
        req.setAttribute("sampleName", SAMPLE_PERIOD_NAME);
        req.setAttribute("sampleStart", today.toString());
        req.setAttribute("sampleEnd", end.toString());
        req.setAttribute("sampleRange", PeriodView.rangeText(today, end));
    }

    /**
     * 오늘부터 3개월(끝나는 날 포함). 예: 12월 6일 → 다음 해 3월 5일.
     * [근거] 예시 자격증(home.jsp의 data-certs)은 2026-12-20까지 2027년 일정이 나온 57개 중에서 골랐다.
     * 정보관리기술사는 1.30(접수 1.5–1.8), 변리사는 2.27(접수 1.11–1.15)에 시험이 있어, 12월과 1월에 처음 열면
     * 겹치는 시험 두 개가 보인다. 2.27 뒤에는 겹치는 시험이 없을 수 있으므로 그때 일정이 나온 자격증으로 바꾼다.
     */
    static LocalDate samplePeriodEnd(LocalDate today) {
        return today.plusMonths(3).minusDays(1);
    }
}
