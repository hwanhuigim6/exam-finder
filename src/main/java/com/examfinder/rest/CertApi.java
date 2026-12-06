package com.examfinder.rest;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.examfinder.dao.CertDao;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.external.QualExamClient;
import com.examfinder.model.Cert;
import com.examfinder.service.CertCatalog;
import com.examfinder.service.CertService;
import com.examfinder.service.ExamFinder;
import com.examfinder.service.ExamMatcher.Match;
import com.examfinder.service.FetchPolicy;
import com.examfinder.service.ScheduleService;
import com.examfinder.service.ScheduleService.RefreshResult;
import com.examfinder.service.ScheduleService.YearResult;
import com.examfinder.service.StoredSchedules;
import com.examfinder.web.Visitor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 자격증 REST API (PLAN.md 8장).
 * GET /api/certs?from=2026-12-21&to=2027-02-28&group=정보통신&q=정보처리 — 시험 찾기 (R2). 조건은 모두 없어도 되고,
 *   없으면 모든 자격증. 화면(/certs)과 같은 결과를 같은 순서(큰 분야, 작은 분야, 종목명 가나다순)로 준다.
 *   기간(from과 to)을 주면 그 기간과 시험이 겹치는 자격증만, 겹치는 시험(exams)과 함께 준다. 외부 API는 부르지 않는다.
 * POST /api/certs/{jmCd}/refresh — 올해와 내년 일정 받기 (R4). 본문 {"retry": true}([다시 시도])이면 언제 받았든 새로 받는다.
 */
@WebServlet(urlPatterns = { "/api/certs", "/api/certs/*" })
public class CertApi extends JsonServlet {

    private static final long serialVersionUID = 1L;

    private final transient CertService service = new CertService(new CertDao(), new GoalDao(),
            new StoredSchedules(new ScheduleDao()));
    private final transient CertDao certDao = new CertDao();
    private final transient QualExamClient client = new QualExamClient();
    private final transient ScheduleService schedules = new ScheduleService(new ScheduleDao(), client);

    @Override
    public void destroy() {
        client.close();
        super.destroy();
    }

    /**
     * 응답: {"count": 3, "items": [{"jmCd": "1320", "name": "정보처리기사", "fieldGroup": "정보통신", …, "added": false}]}
     * 기간을 주면 더한다: "period", items마다 "exams"(접수가 끝나지 않은 겹치는 시험, /api/matches의 items와 같은 모양),
     * "closed"(접수가 끝난 겹치는 시험), "missingCount"(일정을 받지 못해 빠졌을 수 있는 종목 수),
     * "years"(기간에 든 해마다 일정을 받은·공고된 종목 수), "unsupportedYears", "fetchedFrom"·"fetchedTo"(견준 일정을 받은 때)
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            if (hasSubPath(req)) {
                throw notFound();
            }
            String ownerId = Visitor.id(req, resp);
            CertService.Listing listing = service.list(ownerId, req.getParameter("q"), req.getParameter("group"),
                    req.getParameter("from"), req.getParameter("to"));
            writeJson(resp, HttpServletResponse.SC_OK, toJson(listing));
        });
    }

    static ObjectNode toJson(CertService.Listing listing) {
        ObjectNode body = JSON.createObjectNode();
        body.put("count", listing.count());
        ExamFinder.Result found = listing.found();
        Map<String, List<Match>> exams = new HashMap<>();
        if (found != null) {
            ObjectNode period = body.putObject("period");
            period.put("from", found.period().start().toString());
            period.put("to", found.period().end().toString());
            found.hits().forEach(h -> exams.put(h.cert().jmCd(), h.matches()));
        }
        ArrayNode items = body.putArray("items");
        for (CertCatalog.Item item : CertCatalog.flatten(listing.groups())) {
            ObjectNode node = toJson(item.cert()).put("added", item.added());
            if (found != null) {
                ArrayNode list = node.putArray("exams");
                exams.getOrDefault(item.cert().jmCd(), List.of()).forEach(m -> list.add(MatchApi.toJson(m)));
            }
            items.add(node);
        }
        if (found == null) {
            return body;
        }
        ArrayNode closed = body.putArray("closed");
        found.closed().forEach(m -> closed.add(MatchApi.toJson(m)));
        body.put("missingCount", found.missingCerts());
        ArrayNode years = body.putArray("years");
        for (ExamFinder.YearCoverage c : found.coverage()) {
            ObjectNode year = years.addObject();
            year.put("year", c.year());
            year.put("total", c.total());
            year.put("received", c.received());
            year.put("announced", c.announced());
        }
        ArrayNode unsupported = body.putArray("unsupportedYears");
        found.unsupportedYears().forEach(unsupported::add);
        body.put("fetchedFrom", found.oldestFetch() == null ? null : found.oldestFetch().toString());
        body.put("fetchedTo", found.newestFetch() == null ? null : found.newestFetch().toString());
        return body;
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
        // 전문자격은 직무분야가 없어서 둘 다 null로 보낸다
        node.put("fieldGroup", c.fieldGroup());
        node.put("field", c.field());
        return node;
    }
}
