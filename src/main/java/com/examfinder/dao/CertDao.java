package com.examfinder.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.examfinder.model.Cert;

/** cert 테이블 (국가자격 종목 목록). 읽기만 한다. 데이터는 sql/exam_finder.sql에 들어 있다. */
public class CertDao {

    /**
     * 띄어쓰기를 뺀 종목명으로 찾는다. 이름이 검색어와 같은 것, 검색어로 시작하는 것, 짧은 이름 순서.
     *
     * @param compactQuery 띄어쓰기를 뺀 검색어
     * @param containsPattern LIKE 패턴 (%검색어%, 특수문자는 '!'로 이스케이프)
     * @param prefixPattern LIKE 패턴 (검색어%)
     */
    public List<Cert> search(String compactQuery, String containsPattern, String prefixPattern, int limit)
            throws SQLException {
        String sql = """
                SELECT jm_cd, name, qualgb_cd, grade, field
                  FROM cert
                 WHERE REPLACE(name, ' ', '') LIKE ? ESCAPE '!'
                 ORDER BY REPLACE(name, ' ', '') = ? DESC,
                          REPLACE(name, ' ', '') LIKE ? ESCAPE '!' DESC,
                          CHAR_LENGTH(name), name
                 LIMIT ?
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, containsPattern);
            ps.setString(2, compactQuery);
            ps.setString(3, prefixPattern);
            ps.setInt(4, limit);
            try (ResultSet rs = ps.executeQuery()) {
                List<Cert> certs = new ArrayList<>();
                while (rs.next()) {
                    certs.add(read(rs));
                }
                return certs;
            }
        }
    }

    public Optional<Cert> find(String jmCd) throws SQLException {
        String sql = "SELECT jm_cd, name, qualgb_cd, grade, field FROM cert WHERE jm_cd = ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        }
    }

    static Cert read(ResultSet rs) throws SQLException {
        return new Cert(rs.getString("jm_cd"), rs.getString("name"), rs.getString("qualgb_cd"),
                rs.getString("grade"), rs.getString("field"));
    }
}
