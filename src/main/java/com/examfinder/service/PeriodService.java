package com.examfinder.service;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;

import com.examfinder.config.KoreaTime;
import com.examfinder.dao.DbErrors;
import com.examfinder.dao.PeriodDao;
import com.examfinder.model.FreePeriod;

/** 비는 기간 읽기와 추가. 화면 서블릿과 REST 서블릿이 함께 쓴다. */
public class PeriodService {

    /** 한 방문자가 넣을 수 있는 기간 수 [가정: 방학·휴가를 1년치 넣어도 30개면 충분] */
    public static final int MAX_PER_VISITOR = 30;

    private final PeriodDao dao;

    public PeriodService(PeriodDao dao) {
        this.dao = dao;
    }

    public List<FreePeriod> list(String ownerId) throws SQLException {
        return dao.listByOwner(ownerId);
    }

    /**
     * 개수 확인과 저장 사이에 다른 요청이 끼어들면 한도를 하나 넘길 수 있다.
     * 한 사람이 쓰는 목록이라 그대로 둔다. 같은 기간 두 번 저장은 DB 고유 키가 막는다.
     */
    public FreePeriod add(String ownerId, String name, String startDate, String endDate)
            throws InvalidInputException, ConflictException, SQLException {
        PeriodRules.Valid input = PeriodRules.check(name, startDate, endDate, KoreaTime.today());
        if (dao.countByOwner(ownerId) >= MAX_PER_VISITOR) {
            throw new ConflictException("TOO_MANY_PERIODS",
                    "비는 기간은 " + MAX_PER_VISITOR + "개까지 넣을 수 있습니다. 지난 기간을 지운 뒤 넣어 주세요.");
        }
        try {
            return dao.insert(ownerId, input.name(), input.startDate(), input.endDate(), KoreaTime.now());
        } catch (SQLIntegrityConstraintViolationException e) {
            if (e.getErrorCode() == DbErrors.DUPLICATE_ENTRY) {
                throw new ConflictException("DUPLICATE_PERIOD", "같은 날짜의 기간이 이미 있습니다.");
            }
            throw e;
        }
    }
}
