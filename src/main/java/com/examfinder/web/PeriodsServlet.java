package com.examfinder.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.KoreaTime;
import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.PeriodDao;
import com.examfinder.service.PeriodRules;
import com.examfinder.service.PeriodService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 비는 기간 화면 (GET /periods). DB에서 읽어 periods.jsp로 넘긴다.
 * 추가·고치기·지우기는 화면의 JavaScript가 REST API(/api/periods)를 부른 뒤 이 화면을 다시 읽는다 (PLAN.md 3.3).
 */
@WebServlet("/periods")
public class PeriodsServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(PeriodsServlet.class.getName());

    private final transient PeriodService service = new PeriodService(new PeriodDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String ownerId = Visitor.id(req, resp);
        LocalDate today = KoreaTime.today();
        req.setAttribute("today", today.toString());
        req.setAttribute("nameMax", PeriodRules.NAME_MAX);
        try {
            List<PeriodView> periods = service.list(ownerId).stream().map(p -> PeriodView.of(p, today)).toList();
            req.setAttribute("periods", periods);
            markJustChanged(req, periods);
        } catch (MissingConfigException e) {
            req.setAttribute("dbError", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "비는 기간 목록을 읽지 못함", e);
            req.setAttribute("dbError", DbErrors.userMessage(e));
        }
        req.getRequestDispatcher("/WEB-INF/views/periods.jsp").forward(req, resp);
    }

    /**
     * 추가·고치기·지우기 직후에는 app.js가 ?added=ID, ?updated=ID, ?deleted=1 로 이 화면을 연다.
     * 추가하거나 고친 기간이 목록에 있으면 강조하고(changedId), 무엇을 했는지 한 줄로 알린다(changeText).
     * 주소창에 아무 값이나 넣을 수 있으므로 숫자인지, 내 목록에 있는지 확인한다.
     */
    private static void markJustChanged(HttpServletRequest req, List<PeriodView> periods) {
        Long added = idInList(req.getParameter("added"), periods);
        Long updated = idInList(req.getParameter("updated"), periods);
        if (added != null) {
            req.setAttribute("changedId", added);
            req.setAttribute("changeText", "기간을 추가했습니다.");
        } else if (updated != null) {
            req.setAttribute("changedId", updated);
            req.setAttribute("changeText", "기간을 고쳤습니다.");
        } else if ("1".equals(req.getParameter("deleted"))) {
            req.setAttribute("changeText", "기간을 지웠습니다.");
        }
    }

    /** 주소의 값이 내 목록에 있는 기간 번호면 그 번호, 아니면 null. */
    private static Long idInList(String raw, List<PeriodView> periods) {
        if (raw == null || !raw.matches("[0-9]{1,10}")) {
            return null;
        }
        long id = Long.parseLong(raw);
        return periods.stream().anyMatch(p -> p.id() == id) ? id : null;
    }
}
