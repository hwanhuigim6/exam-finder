package com.examfinder.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.AppConfig;
import com.examfinder.config.KoreaTime;
import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.CertDao;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.PeriodDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.model.Cert;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.StoredSchedules;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 자격증 일정표 (GET /certs/1320, PLAN.md 6.3 R6). DB에 저장된 일정만 읽어 cert.jsp로 넘긴다.
 * 오래되었거나 한 번도 받지 않은 해가 있으면, 화면을 먼저 보여 준 뒤 app.js가 POST /api/certs/1320/refresh 를 부른다.
 * /certs(시험 찾기)는 CertsServlet이 맡는다. 정확히 같은 주소가 /certs/* 보다 먼저 고른다 (Servlet 규칙).
 */
@WebServlet("/certs/*")
public class CertServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(CertServlet.class.getName());

    private final transient CertDao certDao = new CertDao();
    private final transient PeriodDao periodDao = new PeriodDao();
    private final transient StoredSchedules schedules = new StoredSchedules(new ScheduleDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String jmCd = jmCd(req);
        if (jmCd == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        boolean keyConfigured = AppConfig.get(AppConfig.Setting.API_KEY).isPresent();
        req.setAttribute("keyConfigured", keyConfigured);
        try {
            Optional<Cert> cert = certDao.find(jmCd);
            if (cert.isEmpty()) {
                resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            LocalDate today = KoreaTime.today();
            List<StoredSchedules.Year> stored = schedules.read(cert.get());
            List<ScheduleYearView> years = stored.stream().map(y -> ScheduleYearView.of(y, keyConfigured, today)).toList();
            // 한 줄 일정표에 내 비는 기간을 옅게 겹쳐 그린다. years와 같은 순서라서 JSP는 같은 번호로 꺼낸다.
            List<FreePeriod> periods = periodDao.listByOwner(Visitor.id(req, resp));
            List<YearTimeline> timelines = stored.stream()
                    .map(y -> YearTimeline.of(y.year(), y.stages(), periods, today)).toList();
            req.setAttribute("cert", cert.get());
            req.setAttribute("years", years);
            req.setAttribute("timelines", timelines);
            req.setAttribute("needsRefresh", years.stream().anyMatch(ScheduleYearView::needsRefresh));
        } catch (MissingConfigException e) {
            req.setAttribute("dbError", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "자격증 일정을 읽지 못함 " + jmCd, e);
            req.setAttribute("dbError", DbErrors.userMessage(e));
        }
        req.getRequestDispatcher("/WEB-INF/views/cert.jsp").forward(req, resp);
    }

    /** /certs/1320 → "1320". 종목코드는 숫자 4자리다 (PLAN.md 7.2). 다른 모양이면 null. */
    private static String jmCd(HttpServletRequest req) {
        String path = req.getPathInfo();
        if (path == null || !path.matches("/\\d{4}")) {
            return null;
        }
        return path.substring(1);
    }
}
