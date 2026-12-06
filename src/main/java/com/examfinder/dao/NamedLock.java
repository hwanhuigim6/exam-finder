package com.examfinder.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * MySQL의 이름 잠금(GET_LOCK). 같은 DB를 쓰는 서버가 둘 켜져 있어도(예: 개발용 Tomcat과 Eclipse의 Tomcat)
 * 모든 자격증 나눠 받기를 한 서버만 하게 한다. 둘이 같이 하면 같은 자격증을 두 번씩 불러 호출 한도를 낭비한다.
 * 잠금은 그 DB 연결에 붙어 있어서, close로 연결을 닫으면 풀린다. 서버가 갑자기 꺼져도 연결이 끊기면 MySQL이 푼다.
 */
public final class NamedLock implements AutoCloseable {

    private final Connection con;

    private NamedLock(Connection con) {
        this.con = con;
    }

    /**
     * 기다리지 않고 잠근다.
     *
     * @return 다른 서버가 잡고 있으면 빈 값
     */
    public static Optional<NamedLock> tryAcquire(String name) throws SQLException {
        Connection con = Db.open();
        boolean acquired = false;
        try (PreparedStatement ps = con.prepareStatement("SELECT GET_LOCK(?, 0)")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                // 1: 잠금, 0: 다른 연결이 잡고 있음, NULL: 오류
                acquired = rs.next() && rs.getInt(1) == 1;
            }
        } finally {
            if (!acquired) {
                con.close();
            }
        }
        return acquired ? Optional.of(new NamedLock(con)) : Optional.empty();
    }

    @Override
    public void close() throws SQLException {
        con.close();
    }
}
