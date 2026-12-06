package com.examfinder.rest;

import java.io.IOException;
import java.util.List;

import com.examfinder.dao.PeriodDao;
import com.examfinder.model.FreePeriod;
import com.examfinder.service.PeriodService;
import com.examfinder.web.Visitor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 비는 기간 REST API (PLAN.md 8장).
 * GET /api/periods(목록), POST /api/periods(추가),
 * GET·PUT·DELETE /api/periods/{id}(한 개 읽기·고치기·지우기).
 * 날짜는 yyyy-MM-dd 문자열로 주고받는다. 남의 기간 번호는 없는 기간과 똑같이 404로 답한다 (PLAN.md 6.4).
 */
@WebServlet(urlPatterns = { "/api/periods", "/api/periods/*" })
public class PeriodApi extends JsonServlet {

    private static final long serialVersionUID = 1L;

    private final transient PeriodService service = new PeriodService(new PeriodDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            String ownerId = Visitor.id(req, resp);
            String id = subPath(req);
            if (id != null) {
                // POST가 Location으로 알려 주는 주소
                FreePeriod period = service.find(ownerId, periodId(id)).orElseThrow(JsonServlet::notFound);
                writeJson(resp, HttpServletResponse.SC_OK, toJson(period));
                return;
            }
            List<FreePeriod> periods = service.list(ownerId);
            ObjectNode body = JSON.createObjectNode();
            ArrayNode items = body.putArray("items");
            periods.forEach(p -> items.add(toJson(p)));
            writeJson(resp, HttpServletResponse.SC_OK, body);
        });
    }

    /** 요청: {"name": "겨울방학", "startDate": "2027-02-01", "endDate": "2027-02-28"} → 201과 저장된 기간 */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            if (hasSubPath(req)) {
                throw notFound();
            }
            JsonNode body = readJsonObject(req);
            String ownerId = Visitor.id(req, resp);
            FreePeriod created = service.add(ownerId, text(body, "name"), text(body, "startDate"),
                    text(body, "endDate"));
            resp.setHeader("Location", req.getContextPath() + "/api/periods/" + created.id());
            writeJson(resp, HttpServletResponse.SC_CREATED, toJson(created));
        });
    }

    /** 고치기. 요청 본문은 추가와 같고 세 값을 모두 보낸다 → 200과 고친 기간 */
    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            long id = periodId(subPath(req));
            JsonNode body = readJsonObject(req);
            String ownerId = Visitor.id(req, resp);
            FreePeriod updated = service.update(ownerId, id, text(body, "name"), text(body, "startDate"),
                    text(body, "endDate")).orElseThrow(JsonServlet::notFound);
            writeJson(resp, HttpServletResponse.SC_OK, toJson(updated));
        });
    }

    /** 지우기 → 204. 없거나 이미 지운 기간이면 404. */
    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            long id = periodId(subPath(req));
            String ownerId = Visitor.id(req, resp);
            if (!service.remove(ownerId, id)) {
                throw notFound();
            }
            resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
        });
    }

    /**
     * /api/periods/7 → 7. 번호가 없거나(목록 전체를 고치거나 지우는 기능은 없음), 숫자가 아니거나,
     * DB의 번호(INT UNSIGNED, 10자리까지)가 될 수 없는 값이면 없는 주소로 보고 404를 던진다.
     */
    static long periodId(String segment) throws HttpProblem {
        if (segment == null || !segment.matches("[1-9][0-9]{0,9}")) {
            throw notFound();
        }
        return Long.parseLong(segment);
    }

    private static ObjectNode toJson(FreePeriod p) {
        ObjectNode node = JSON.createObjectNode();
        node.put("id", p.id());
        node.put("name", p.name());
        node.put("startDate", p.startDate().toString());
        node.put("endDate", p.endDate().toString());
        return node;
    }
}
