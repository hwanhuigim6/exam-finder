package com.examfinder.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.AppConfig;
import com.examfinder.config.KoreaTime;
import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.CertDao;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.PeriodDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.model.Cert;
import com.examfinder.service.CertCatalog;
import com.examfinder.service.CertRules;
import com.examfinder.service.CertService;
import com.examfinder.service.GoalService;
import com.examfinder.service.InvalidInputException;
import com.examfinder.service.PeriodRules;
import com.examfinder.service.PeriodService;
import com.examfinder.service.StoredSchedules;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 시험 찾기 화면 (GET /certs?from=2026-12-21&to=2027-02-28&group=건설&q=검색어, PLAN.md 12장 결정 6·7).
 * 기간을 고르지 않으면 모든 자격증을 분야별 가나다순으로, 고르면 그 기간과 시험이 겹치는 자격증만 그려 certs.jsp로 넘긴다.
 * 조건은 주소에 담아서, 새로고침하거나 뒤로 가도 같은 목록이 보인다.
 * 담기·빼기는 JavaScript가 REST API를 부른 뒤 이 화면을 다시 읽는다 (PLAN.md 3.3).
 */
@WebServlet("/certs")
public class CertsServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(CertsServlet.class.getName());

    private final transient GoalService goals = new GoalService(new CertDao(), new GoalDao());
    private final transient CertService certs = new CertService(new CertDao(), new GoalDao(),
            new StoredSchedules(new ScheduleDao()));
    private final transient PeriodService periods = new PeriodService(new PeriodDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String ownerId = Visitor.id(req, resp);
        LocalDate today = KoreaTime.today();
        req.setAttribute("today", today.toString());
        req.setAttribute("queryMax", CertRules.QUERY_MAX);
        req.setAttribute("goalMax", GoalService.MAX_PER_VISITOR);
        try {
            List<Cert> myGoals = goals.list(ownerId);
            req.setAttribute("goals", myGoals);
            markJustAdded(req, myGoals);
            List<PeriodView> saved = periods.list(ownerId).stream()
                    .map(p -> PeriodView.of(p, today))
                    .filter(p -> !p.state().equals("ended"))
                    .toList();
            req.setAttribute("savedPeriods", saved);
            CertService.Listing catalog = listCatalog(req, ownerId, today);
            req.setAttribute("catalog", catalog);
            if (catalog.periodChosen()) {
                boolean keyConfigured = AppConfig.get(AppConfig.Setting.API_KEY).isPresent();
                FinderView finder = FinderView.of(catalog.found(), today, keyConfigured);
                req.setAttribute("finder", finder);
                boolean alreadySaved = isSaved(saved, finder.from(), finder.to());
                req.setAttribute("finderSaved", alreadySaved);
                markPeriodSaved(req, alreadySaved);
                // 이미 시작한 기간(방학 중)을 고른 주소면 시작일 입력칸이 지난 날짜도 받게 한다
                String todayText = today.toString();
                req.setAttribute("periodMin", finder.from().compareTo(todayText) < 0 ? finder.from() : todayText);
            } else {
                req.setAttribute("periodMin", today.toString());
            }
        } catch (MissingConfigException e) {
            req.setAttribute("dbError", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "시험 찾기 목록을 읽지 못함", e);
            req.setAttribute("dbError", DbErrors.userMessage(e));
        }
        req.getRequestDispatcher("/WEB-INF/views/certs.jsp").forward(req, resp);
    }

    /**
     * 조건이 틀렸으면 까닭을 알린다. 입력칸에 지난 날짜를 적거나 주소창에 직접 적으면 생긴다.
     * 기간만 틀렸으면 기간을 빼고 분야·이름으로 찾고, 분야·이름이 틀렸으면 모든 자격증을 보여 준다.
     */
    private CertService.Listing listCatalog(HttpServletRequest req, String ownerId, LocalDate today)
            throws SQLException {
        String from = req.getParameter("from");
        String to = req.getParameter("to");
        try {
            PeriodRules.optionalRange(from, to, today);
        } catch (InvalidInputException e) {
            req.setAttribute("filterError", e.getMessage() + " 그래서 기간 없이 찾았습니다.");
            from = null;
            to = null;
        }
        try {
            return certs.list(ownerId, req.getParameter("q"), req.getParameter("group"), from, to);
        } catch (InvalidInputException e) {
            req.setAttribute("filterError", e.getMessage() + " 그래서 모든 자격증을 보여 줍니다.");
            return certs.listAll(ownerId);
        }
    }

    private static boolean isSaved(List<PeriodView> saved, String from, String to) {
        return saved.stream().anyMatch(p -> p.startDate().toString().equals(from) && p.endDate().toString().equals(to));
    }

    /**
     * 담은 직후에는 app.js가 ?added=종목코드 로 이 화면을 연다. 그 자격증이 내 목록에 있으면 강조하고 "담았습니다"를 보여 준다.
     * 그 자격증이 든 분야 묶음은 펼쳐 둔다. 주소창에 아무 값이나 넣을 수 있으므로 내 목록에 있는 코드인지 확인한다.
     */
    private static void markJustAdded(HttpServletRequest req, List<Cert> goals) {
        String raw = req.getParameter("added");
        if (raw == null) {
            return;
        }
        goals.stream().filter(c -> c.jmCd().equals(raw)).findFirst().ifPresent(c -> {
            req.setAttribute("addedCert", c);
            req.setAttribute("openGroup", CertCatalog.groupNameOf(c));
        });
    }

    /**
     * 기간을 고른 채 담으면 app.js가 그 기간도 저장하고 &periodSaved=1(저장함) 또는 0(저장하지 못함)을 붙인다.
     * "저장했습니다"는 그 기간이 정말 내 목록에 있을 때만 보여 준다.
     */
    private static void markPeriodSaved(HttpServletRequest req, boolean alreadySaved) {
        if (req.getAttribute("addedCert") == null) {
            return;
        }
        String raw = req.getParameter("periodSaved");
        if ("1".equals(raw) && alreadySaved) {
            req.setAttribute("periodNote", "saved");
        } else if ("0".equals(raw)) {
            req.setAttribute("periodNote", "failed");
        }
    }
}
