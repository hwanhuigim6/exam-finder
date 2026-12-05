package com.examfinder.rest;

import java.io.IOException;

import com.examfinder.dao.CertDao;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.external.QualExamClient;
import com.examfinder.model.Cert;
import com.examfinder.service.CertService;
import com.examfinder.service.FetchPolicy;
import com.examfinder.service.ScheduleService;
import com.examfinder.service.ScheduleService.RefreshResult;
import com.examfinder.service.ScheduleService.YearResult;
import com.examfinder.web.Visitor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 자격증 REST API (PLAN.md 8장).
 * GET /api/certs?q=정보처리 — 이름 검색 (R2). cert 테이블만 읽고 외부 API는 부르지 않는다.
 * POST /api/certs/{jmCd}/refresh — 올해와 내년 일정 받기 (R4). 본문 {"retry": true}이면 실패 직후의 10분 기다림을 건너뛴다.
 */
@WebServlet(urlPatterns = { "/api/certs", "/api/certs/*" })
public class CertApi extends JsonServlet {

    private static final long serialVersionUID = 1L;

    private final transient CertService service = new CertService(new CertDao(), new GoalDao());
    private final transient CertDao certDao = new CertDao();
    private final transient QualExamClient client = new QualExamClient();
    private final transient ScheduleService schedules = new ScheduleService(new ScheduleDao(), client);

    @Override
    public void destroy() {
        client.close();
        super.destroy();
    }

    /** 응답: {"items": [{"jmCd": "1320", "name": "정보처리기사", …, "added": false}], "hasMore": false} */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            if (hasSubPath(req)) {
                throw notFound();
            }
            String ownerId = Visitor.id(req, resp);
            CertService.SearchResult result = service.search(ownerId, req.getParameter("q"));
            ObjectNode body = JSON.createObjectNode();
            ArrayNode items = body.putArray("items");
            result.items().forEach(hit -> items.add(toJson(hit.cert()).put("added", hit.added())));
            body.put("hasMore", result.hasMore());
            writeJson(resp, HttpServletResponse.SC_OK, body);
        });
    }

    /**
     * 응답: {"jmCd": "1320", "years": [{"year": 2026, "status": "UPDATED", "rows": 6, "fetchedAt": "…"}, …]}
     * 한 해라도 받지 못하면 502와 함께 error를 더한다. 받은 해의 일정은 저장되어 있다.
     */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            String jmCd = refreshTarget(req);
            Cert cert = certDao.find(jmCd).orElseThrow(JsonServlet::notFound);
            FetchPolicy.Mode mode = readRetry(req) ? FetchPolicy.Mode.RETRY : FetchPolicy.Mode.NORMAL;
            RefreshResult result = schedules.refresh(cert, mode);
            ObjectNode body = JSON.createObjectNode();
            int status = HttpServletResponse.SC_OK;
            YearResult firstFailure = result.years().stream()
                    .filter(y -> y.status() == ScheduleService.Status.FAILED).findFirst().orElse(null);
            if (firstFailure != null) {
                status = HttpServletResponse.SC_BAD_GATEWAY;
                ObjectNode error = body.putObject("error");
                error.put("code", "SCHEDULE_FETCH_FAILED");
                error.put("message", firstFailure.error().userMessage());
            }
            body.put("jmCd", result.jmCd());
            ArrayNode years = body.putArray("years");
            result.years().forEach(y -> years.add(toJson(y)));
            writeJson(resp, status, body);
        });
    }

    /** /api/certs/1320/refresh → "1320". 다른 모양의 주소는 404. */
    private static String refreshTarget(HttpServletRequest req) throws HttpProblem {
        String path = req.getPathInfo();
        String[] parts = path == null ? new String[0] : path.substring(1).split("/");
        if (parts.length != 2 || !parts[0].matches("\\d{4}") || !parts[1].equals("refresh")) {
            throw notFound();
        }
        return parts[0];
    }

    /** 본문은 없어도 된다. 있으면 JSON 객체여야 한다 (다른 사이트의 폼 요청을 막는 검사, JsonServlet). */
    private static boolean readRetry(HttpServletRequest req) throws HttpProblem, IOException {
        if (req.getContentType() == null && req.getContentLengthLong() <= 0) {
            return false;
        }
        JsonNode body = readJsonObject(req);
        return body.path("retry").asBoolean(false);
    }

    private static ObjectNode toJson(YearResult y) {
        ObjectNode node = JSON.createObjectNode();
        node.put("year", y.year());
        node.put("status", y.status().name());
        node.put("rows", y.rows());
        node.put("fetchedAt", y.fetchedAt() == null ? null : y.fetchedAt().toString());
        if (y.error() != null) {
            ObjectNode error = node.putObject("error");
            error.put("code", y.error().name());
            error.put("message", y.error().userMessage());
        }
        return node;
    }

    /** 자격증 하나의 JSON. 담기 API(GoalApi)도 같은 모양을 쓴다. */
    static ObjectNode toJson(Cert c) {
        ObjectNode node = JSON.createObjectNode();
        node.put("jmCd", c.jmCd());
        node.put("name", c.name());
        node.put("qualgbCd", c.qualgbCd());
        node.put("qualification", c.qualificationName());
        node.put("grade", c.grade());
        // 전문자격은 직무분야가 없어서 null로 보낸다
        node.put("field", c.field());
        return node;
    }
}
