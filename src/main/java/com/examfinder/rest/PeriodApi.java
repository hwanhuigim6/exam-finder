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
 * 1단계: GET /api/periods(목록), POST /api/periods(추가). 한 개 읽기·수정·삭제는 5단계에서 더한다.
 * 날짜는 yyyy-MM-dd 문자열로 주고받는다.
 */
@WebServlet(urlPatterns = { "/api/periods", "/api/periods/*" })
public class PeriodApi extends JsonServlet {

    private static final long serialVersionUID = 1L;

    private final transient PeriodService service = new PeriodService(new PeriodDao());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            if (hasSubPath(req)) {
                throw notFound();
            }
            String ownerId = Visitor.id(req, resp);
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

    private static ObjectNode toJson(FreePeriod p) {
        ObjectNode node = JSON.createObjectNode();
        node.put("id", p.id());
        node.put("name", p.name());
        node.put("startDate", p.startDate().toString());
        node.put("endDate", p.endDate().toString());
        return node;
    }
}
