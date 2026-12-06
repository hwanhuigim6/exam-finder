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
     * 모든 종목 (613개, 2026-12-06 목록). 줄 세우기와 묶기는 CertCatalog가 한다.
     * 한글 가나다순은 Java의 Collator로 맞추는데, MySQL 정렬 규칙(utf8mb4_0900_ai_ci)과 같은지 확인하지 않았으므로 여기서는 줄 세우지 않는다.
     */
    public List<Cert> listAll() throws SQLException {
        String sql = "SELECT jm_cd, name, qualgb_cd, grade, field_group, field FROM cert";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            List<Cert> certs = new ArrayList<>();
            while (rs.next()) {
                certs.add(read(rs));
            }
            return certs;
        }
    }

    public Optional<Cert> find(String jmCd) throws SQLException {
        String sql = "SELECT jm_cd, name, qualgb_cd, grade, field_group, field FROM cert WHERE jm_cd = ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, jmCd);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        }
    }

    static Cert read(ResultSet rs) throws SQLException {
        return new Cert(rs.getString("jm_cd"), rs.getString("name"), rs.getString("qualgb_cd"),
                rs.getString("grade"), rs.getString("field_group"), rs.getString("field"));
    }
}
