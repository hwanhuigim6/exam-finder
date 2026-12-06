package com.examfinder.rest;

import java.io.IOException;
import java.time.LocalDate;

import com.examfinder.config.AppConfig;
import com.examfinder.dao.GoalDao;
import com.examfinder.dao.PeriodDao;
import com.examfinder.dao.ScheduleDao;
import com.examfinder.model.DateRange;
import com.examfinder.service.ExamMatcher.Match;
import com.examfinder.service.ExamMatcher.Part;
import com.examfinder.service.MatchService;
import com.examfinder.service.StoredSchedules;
import com.examfinder.web.ScheduleYearView;
import com.examfinder.web.Visitor;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 겹치는 시험 REST API (PLAN.md 8장): GET /api/matches. 첫 화면과 같은 MatchService를 써서 결과가 같다.
 * 방문자의 쿠키로 범위를 좁히므로 다른 방문자의 결과는 볼 수 없다.
 */
@WebServlet("/api/matches")
public class MatchApi extends JsonServlet {

    private static final long serialVersionUID = 1L;

    private final transient MatchService service = new MatchService(new GoalDao(), new PeriodDao(),
            new StoredSchedules(new ScheduleDao()));

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        respond(resp, () -> {
            String ownerId = Visitor.id(req, resp);
            boolean keyConfigured = AppConfig.get(AppConfig.Setting.API_KEY).isPresent();
            writeJson(resp, HttpServletResponse.SC_OK, toJson(service.find(ownerId), keyConfigured));
        });
    }

    /**
     * 응답: {"today": "…", "items": [겹치는 시험…], "schedules": [{"jmCd", "year", "state"}…]}.
     * schedules는 담은 자격증의 해마다 일정 상태다 (ok, not-announced, stale, failed, pending).
     * items가 비었을 때 "겹치는 시험이 없다"와 "일정을 받지 못했다"를 구별할 수 있게 함께 준다.
     */
    static ObjectNode toJson(MatchService.Result result, boolean keyConfigured) {
        ObjectNode body = JSON.createObjectNode();
        body.put("today", result.today().toString());
        ArrayNode items = body.putArray("items");
        result.matches().forEach(m -> items.add(toJson(m)));
        ArrayNode schedules = body.putArray("schedules");
        for (StoredSchedules.CertSchedule cert : result.schedules()) {
            for (StoredSchedules.Year year : cert.years()) {
                ObjectNode node = schedules.addObject();
                node.put("jmCd", cert.cert().jmCd());
                node.put("year", year.year());
                node.put("state", ScheduleYearView.of(year, keyConfigured, result.today()).state());
            }
        }
        return body;
    }

    /** 겹치는 시험 하나. 시험 찾기(GET /api/certs?from=&to=)도 같은 모양을 쓴다. */
    static ObjectNode toJson(Match m) {
        ObjectNode node = JSON.createObjectNode();
        node.put("jmCd", m.cert().jmCd());
        node.put("certName", m.cert().name());
        node.put("year", m.stage().year());
        node.put("round", m.stage().round());
        node.put("stage", m.stage().name());
        node.put("practical", m.stage().practical());
        node.put("examStart", date(m.stage().exam().start()));
        node.put("examEnd", date(m.stage().exam().end()));

        ObjectNode overlap = node.putObject("overlap");
        overlap.put("type", m.overlap().type().name());
        overlap.put("days", m.overlap().days());
        ArrayNode parts = overlap.putArray("parts");
        for (Part p : m.overlap().parts()) {
            ObjectNode part = parts.addObject();
            part.put("start", date(p.start()));
            part.put("end", date(p.end()));
            part.put("days", p.days());
            ArrayNode periods = part.putArray("periods");
            p.span().names().forEach(periods::add);
        }

        ObjectNode registration = node.putObject("registration");
        registration.put("status", m.registration().kind().name());
        registration.put("date", date(m.registration().date()));
        registration.put("merged", m.stage().registrationMerged());
        ArrayNode ranges = registration.putArray("ranges");
        for (DateRange r : m.stage().registrations()) {
            ObjectNode range = ranges.addObject();
            range.put("start", date(r.start()));
            range.put("end", date(r.end()));
        }

        node.put("fetchedAt", m.fetchedAt() == null ? null : m.fetchedAt().toString());
        return node;
    }

    private static String date(LocalDate date) {
        return date == null ? null : date.toString();
    }
}
