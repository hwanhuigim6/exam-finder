package com.examfinder.rest;

import java.io.IOException;
import java.util.List;

import com.examfinder.dao.CertDao;
import com.examfinder.dao.GoalDao;
import com.examfinder.model.Cert;
import com.examfinder.service.GoalService;
import com.examfinder.web.Visitor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 담은 자격증 REST API (PLAN.md 8장 R3, R7).
 * GET /api/goals(목록), GET /api/goals/{jmCd}(한 개), POST /api/goals(담기), DELETE /api/goals/{jmCd}(빼기).
 * 다른 방문자의 목록은 볼 수 없다. 모든 요청이 쿠키의 방문자 ID로 범위를 좁힌다.
 */
@WebServlet(urlPatterns = { "/api/goals", "/api/goals/*" })
public class GoalApi extends JsonServlet {

    private static final long serialVersionUID = 1L;

    private final transient GoalService service = new GoalService(new CertDao(), new GoalDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            String ownerId = Visitor.id(req, resp);
            String jmCd = subPath(req);
            if (jmCd != null) {
                // POST가 Location으로 알려 주는 주소. 담지 않은 자격증이면 404.
                Cert cert = service.find(ownerId, jmCd).orElseThrow(JsonServlet::notFound);
                writeJson(resp, HttpServletResponse.SC_OK, CertApi.toJson(cert));
                return;
            }
            List<Cert> goals = service.list(ownerId);
            ObjectNode body = JSON.createObjectNode();
            ArrayNode items = body.putArray("items");
            goals.forEach(c -> items.add(CertApi.toJson(c)));
            body.put("max", GoalService.MAX_PER_VISITOR);
            writeJson(resp, HttpServletResponse.SC_OK, body);
        });
    }

    /** 요청: {"jmCd": "1320"} → 201과 담은 자격증 */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            if (hasSubPath(req)) {
                throw notFound();
            }
            JsonNode body = readJsonObject(req);
            String ownerId = Visitor.id(req, resp);
            Cert added = service.add(ownerId, text(body, "jmCd"));
            resp.setHeader("Location", req.getContextPath() + "/api/goals/" + added.jmCd());
            writeJson(resp, HttpServletResponse.SC_CREATED, CertApi.toJson(added));
        });
    }

    /** 빼기. 담겨 있지 않았으면 404. 받아 둔 시험 일정은 다른 방문자도 쓰므로 지우지 않는다. */
    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            String jmCd = subPath(req);
            if (jmCd == null) {
                // 목록 전체를 한 번에 지우는 기능은 만들지 않는다
                throw notFound();
            }
            String ownerId = Visitor.id(req, resp);
            if (!service.remove(ownerId, jmCd)) {
                throw notFound();
            }
            resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
        });
    }
}
