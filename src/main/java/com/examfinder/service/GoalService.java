package com.examfinder.service;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.Optional;

import com.examfinder.config.KoreaTime;
import com.examfinder.dao.CertDao;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.GoalDao;
import com.examfinder.model.Cert;

/** 담은 자격증 읽기, 담기, 빼기 (PLAN.md 6.3 R3, R7). 화면 서블릿과 REST 서블릿이 함께 쓴다. */
public class GoalService {

    /** 한 방문자가 담을 수 있는 자격증 수 (PLAN.md 8장 [가정]). */
    public static final int MAX_PER_VISITOR = 20;

    private final CertDao certDao;
    private final GoalDao goalDao;

    public GoalService(CertDao certDao, GoalDao goalDao) {
        this.certDao = certDao;
        this.goalDao = goalDao;
    }

    public List<Cert> list(String ownerId) throws SQLException {
        return goalDao.listByOwner(ownerId);
    }

    /** 담은 것 중 하나. 담지 않았거나 코드 모양이 틀리면 빈 값. */
    public Optional<Cert> find(String ownerId, String rawJmCd) throws SQLException {
        String jmCd = rawJmCd == null ? "" : rawJmCd.strip();
        return list(ownerId).stream().filter(c -> c.jmCd().equals(jmCd)).findFirst();
    }

    /**
     * 개수 확인과 저장 사이에 다른 요청이 끼어들면 한도를 하나 넘길 수 있다.
     * 한 사람이 쓰는 목록이라 그대로 둔다. 같은 자격증 두 번 담기는 DB 기본 키가 막는다.
     */
    public Cert add(String ownerId, String rawJmCd) throws InvalidInputException, ConflictException, SQLException {
        String jmCd = CertRules.checkJmCd(rawJmCd);
        Cert cert = certDao.find(jmCd).orElseThrow(() -> new InvalidInputException("UNKNOWN_CERT",
                "없는 종목코드입니다: " + jmCd + ". 검색해서 나온 자격증을 담아 주세요."));
        if (goalDao.countByOwner(ownerId) >= MAX_PER_VISITOR) {
            throw new ConflictException("TOO_MANY_GOALS",
                    "자격증은 " + MAX_PER_VISITOR + "개까지 담을 수 있습니다. 필요 없는 것을 뺀 뒤 담아 주세요.");
        }
        try {
            goalDao.insert(ownerId, jmCd, KoreaTime.now());
        } catch (SQLIntegrityConstraintViolationException e) {
            if (e.getErrorCode() == DbErrors.DUPLICATE_ENTRY) {
                throw new ConflictException("ALREADY_ADDED", "이미 담은 자격증입니다: " + cert.name());
            }
            throw e;
        }
        return cert;
    }

    /** @return 뺐으면 true, 담겨 있지 않았으면 false */
    public boolean remove(String ownerId, String rawJmCd) throws InvalidInputException, SQLException {
        return goalDao.delete(ownerId, CertRules.checkJmCd(rawJmCd));
    }
}
