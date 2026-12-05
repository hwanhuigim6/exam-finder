package com.examfinder.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.examfinder.config.MissingConfigException;
import com.examfinder.dao.CertDao;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.GoalDao;
import com.examfinder.model.Cert;
import com.examfinder.service.CertRules;
import com.examfinder.service.GoalService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 자격증 담기 화면 (GET /certs). 담은 자격증은 DB에서 읽어 certs.jsp로 넘긴다.
 * 검색 결과는 화면의 JavaScript가 GET /api/certs?q= 로 받아 그린다.
 * 담기·빼기는 JavaScript가 REST API를 부른 뒤 이 화면을 다시 읽는다 (PLAN.md 3.3).
 */
@WebServlet("/certs")
public class CertsServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(CertsServlet.class.getName());

    private final transient GoalService service = new GoalService(new CertDao(), new GoalDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String ownerId = Visitor.id(req, resp);
        req.setAttribute("queryMax", CertRules.QUERY_MAX);
        req.setAttribute("goalMax", GoalService.MAX_PER_VISITOR);
        try {
            List<Cert> goals = service.list(ownerId);
            req.setAttribute("goals", goals);
            markJustAdded(req, goals);
        } catch (MissingConfigException e) {
            req.setAttribute("dbError", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "담은 자격증을 읽지 못함", e);
            req.setAttribute("dbError", DbErrors.userMessage(e));
        }
        req.getRequestDispatcher("/WEB-INF/views/certs.jsp").forward(req, resp);
    }

    /**
     * 담은 직후에는 app.js가 ?added=종목코드 로 이 화면을 연다. 그 자격증이 내 목록에 있으면 강조하고 "담았습니다"를 보여 준다.
     * 주소창에 아무 값이나 넣을 수 있으므로 내 목록에 있는 코드인지 확인한다.
     */
    private static void markJustAdded(HttpServletRequest req, List<Cert> goals) {
        String raw = req.getParameter("added");
        if (raw == null) {
            return;
        }
        goals.stream().filter(c -> c.jmCd().equals(raw)).findFirst()
                .ifPresent(c -> req.setAttribute("addedCert", c));
    }
}
