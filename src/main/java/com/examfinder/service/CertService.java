package com.examfinder.service;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.examfinder.dao.CertDao;
import com.examfinder.dao.GoalDao;
import com.examfinder.model.Cert;

/** 자격증 검색. 외부 API는 부르지 않고 cert 테이블만 읽는다 (PLAN.md 6.3 R2). */
public class CertService {

    /** 검색 결과 한 줄. added는 이 방문자가 이미 담았는지. */
    public record Hit(Cert cert, boolean added) {
    }

    /** hasMore는 RESULT_MAX개보다 더 있는지. */
    public record SearchResult(List<Hit> items, boolean hasMore) {
    }

    private final CertDao certDao;
    private final GoalDao goalDao;

    public CertService(CertDao certDao, GoalDao goalDao) {
        this.certDao = certDao;
        this.goalDao = goalDao;
    }

    public SearchResult search(String ownerId, String rawQuery) throws InvalidInputException, SQLException {
        String query = CertRules.compactQuery(rawQuery);
        // 하나 더 읽어서 RESULT_MAX개보다 많은지 안다
        List<Cert> found = certDao.search(query, CertRules.containsPattern(query), CertRules.prefixPattern(query),
                CertRules.RESULT_MAX + 1);
        Set<String> mine = goalDao.listByOwner(ownerId).stream().map(Cert::jmCd).collect(Collectors.toSet());
        List<Hit> hits = found.stream()
                .limit(CertRules.RESULT_MAX)
                .map(c -> new Hit(c, mine.contains(c.jmCd())))
                .toList();
        return new SearchResult(hits, found.size() > CertRules.RESULT_MAX);
    }
}
