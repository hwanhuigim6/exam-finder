package com.examfinder.service;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.examfinder.config.KoreaTime;
import com.examfinder.dao.CertDao;
import com.examfinder.dao.GoalDao;
import com.examfinder.model.Cert;
import com.examfinder.model.DateRange;
import com.examfinder.service.CertCatalog.Group;
import com.examfinder.service.CertCatalog.Item;

/**
 * 시험 찾기의 자격증 목록 (분야별 가나다순, 검색어·분야·비는 기간으로 좁히기). 외부 API는 부르지 않는다 (PLAN.md 6.3 R2).
 * 기간을 고르지 않으면 cert 테이블만 읽고, 고르면 저장된 일정도 읽어 그 기간과 시험이 겹치는 자격증만 남긴다.
 */
public class CertService {

    /** 기간으로 거른 결과가 이만큼 이하면 분야 묶음을 모두 펼친다. 많으면 접어 두고 고르게 한다. */
    static final int EXPAND_MAX = 30;

    /**
     * 화면(CertsServlet)과 REST API(CertApi)가 함께 쓰는 결과.
     *
     * @param groupNames 분야 고르기의 선택지 (좁히기 전의 모든 큰 분야)
     * @param query 띄어쓰기를 뺀 검색어. 없으면 null
     * @param group 고른 큰 분야. 없으면 null
     * @param groups 남은 자격증. 기간을 골랐으면 접수가 끝나지 않은 겹치는 시험이 있는 자격증만
     * @param found 기간으로 거른 결과. 기간을 고르지 않았으면 null
     */
    public record Listing(List<String> groupNames, String query, String group, List<Group> groups,
            ExamFinder.Result found) {

        /** 좁힌 뒤 남은 종목 수. */
        public int count() {
            return groups.stream().mapToInt(Group::count).sum();
        }

        /** 검색어나 분야로 좁혔는지. */
        public boolean filtered() {
            return query != null || group != null;
        }

        /** 비는 기간을 골랐는지. */
        public boolean periodChosen() {
            return found != null;
        }

        /** 분야 묶음을 모두 펼칠까: 검색어·분야로 좁혔거나, 기간으로 거른 결과가 적을 때. */
        public boolean expandAll() {
            return filtered() || (periodChosen() && count() <= EXPAND_MAX);
        }
    }

    private final CertDao certDao;
    private final GoalDao goalDao;
    private final StoredSchedules stored;

    public CertService(CertDao certDao, GoalDao goalDao, StoredSchedules stored) {
        this.certDao = certDao;
        this.goalDao = goalDao;
        this.stored = stored;
    }

    /**
     * @param rawQuery 주소의 q. 비어도 된다
     * @param rawGroup 주소의 group. 비어도 된다
     * @param rawFrom 주소의 from (yyyy-MM-dd). to와 함께 비어도 된다
     * @param rawTo 주소의 to (yyyy-MM-dd)
     * @throws InvalidInputException 검색어가 30자를 넘음, 없는 분야, 기간이 틀림(비는 기간 추가와 같은 규칙)
     */
    public Listing list(String ownerId, String rawQuery, String rawGroup, String rawFrom, String rawTo)
            throws InvalidInputException, SQLException {
        LocalDate today = KoreaTime.today();
        String query = CertRules.optionalQuery(rawQuery);
        DateRange period = PeriodRules.optionalRange(rawFrom, rawTo, today);
        List<Cert> all = certDao.listAll();
        List<String> groupNames = CertCatalog.groupNames(all);
        String group = CertCatalog.checkGroup(rawGroup, groupNames);
        Set<String> mine = mine(ownerId);
        List<Group> narrowed = CertCatalog.build(all, mine, query, group);
        if (period == null) {
            return new Listing(groupNames, query, group, narrowed, null);
        }
        List<Cert> candidates = CertCatalog.flatten(narrowed).stream().map(Item::cert).toList();
        ExamFinder.Result found = ExamFinder.find(stored.readAll(candidates), period, ScheduleService.yearsToShow(),
                today);
        Set<String> hitCodes = found.hits().stream().map(h -> h.cert().jmCd()).collect(Collectors.toSet());
        List<Cert> hitCerts = candidates.stream().filter(c -> hitCodes.contains(c.jmCd())).toList();
        return new Listing(groupNames, query, group, CertCatalog.build(hitCerts, mine, null, null), found);
    }

    /** 좁히지 않은 모든 자격증. 주소의 조건이 틀렸을 때 화면이 대신 보여 준다. */
    public Listing listAll(String ownerId) throws SQLException {
        List<Cert> all = certDao.listAll();
        return new Listing(CertCatalog.groupNames(all), null, null, CertCatalog.build(all, mine(ownerId), null, null),
                null);
    }

    private Set<String> mine(String ownerId) throws SQLException {
        return goalDao.listByOwner(ownerId).stream().map(Cert::jmCd).collect(Collectors.toSet());
    }
}
