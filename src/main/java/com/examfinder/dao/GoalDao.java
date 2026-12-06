package com.examfinder.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.examfinder.model.Cert;

/** goal 테이블 (방문자가 담은 자격증). 모든 쿼리는 방문자 ID(owner_id)로 범위를 좁힌다. */
public class GoalDao {

    /** 먼저 담은 순서. */
    public List<Cert> listByOwner(String ownerId) throws SQLException {
        String sql = """
                SELECT c.jm_cd, c.name, c.qualgb_cd, c.grade, c.field_group, c.field
                  FROM goal g
                  JOIN cert c ON c.jm_cd = g.jm_cd
                 WHERE g.owner_id = ?
                 ORDER BY g.added_at, c.name
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Cert> certs = new ArrayList<>();
                while (rs.next()) {
                    certs.add(CertDao.read(rs));
                }
                return certs;
            }
        }
    }

    /** 누구든 한 명이라도 담은 자격증 (자격구분별). 하루 1번 새 일정 확인이 이 자격증들의 일정만 새로 받는다. */
    public List<Cert> addedByAnyone(String qualgbCd) throws SQLException {
        String sql = """
                SELECT DISTINCT c.jm_cd, c.name, c.qualgb_cd, c.grade, c.field_group, c.field
                  FROM goal g
                  JOIN cert c ON c.jm_cd = g.jm_cd
                 WHERE c.qualgb_cd = ?
                 ORDER BY c.jm_cd
                """;
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, qualgbCd);
            try (ResultSet rs = ps.executeQuery()) {
                List<Cert> certs = new ArrayList<>();
                while (rs.next()) {
                    certs.add(CertDao.read(rs));
                }
                return certs;
            }
        }
    }

    public int countByOwner(String ownerId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM goal WHERE owner_id = ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** @throws java.sql.SQLIntegrityConstraintViolationException 이미 담은 자격증일 때 (MySQL 오류 1062) */
    public void insert(String ownerId, String jmCd, LocalDateTime addedAt) throws SQLException {
        String sql = "INSERT INTO goal (owner_id, jm_cd, added_at) VALUES (?, ?, ?)";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ownerId);
            ps.setString(2, jmCd);
            ps.setTimestamp(3, Timestamp.valueOf(addedAt));
            ps.executeUpdate();
        }
    }

    /** @return 지웠으면 true, 담겨 있지 않았으면 false */
    public boolean delete(String ownerId, String jmCd) throws SQLException {
        String sql = "DELETE FROM goal WHERE owner_id = ? AND jm_cd = ?";
        try (Connection con = Db.open(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ownerId);
            ps.setString(2, jmCd);
            return ps.executeUpdate() > 0;
        }
    }
}
