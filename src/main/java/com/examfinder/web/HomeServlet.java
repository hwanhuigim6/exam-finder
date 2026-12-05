package com.examfinder.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.AppConfig;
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

    private final transient MatchService service = new MatchService(new GoalDao(), new PeriodDao(),
            new StoredSchedules(new ScheduleDao()));

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String ownerId = Visitor.id(req, resp);
        boolean keyConfigured = AppConfig.get(AppConfig.Setting.API_KEY).isPresent();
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
}
