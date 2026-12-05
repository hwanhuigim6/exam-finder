package com.examfinder.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import com.examfinder.config.AppConfig;
import com.examfinder.config.AppConfig.Setting;

/**
 * DB 연결. 요청마다 열고 try-with-resources로 닫는다.
 * 사용자가 적은 개인용 서비스라 커넥션 풀은 두지 않는다 [가정: 동시 사용자 수십 명 이하].
 */
public final class Db {

    static {
        // Tomcat에서는 WEB-INF/lib의 드라이버가 자동 등록되지 않는 경우가 있어 직접 불러 둔다.
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Db() {
    }

    /** @throws com.examfinder.config.MissingConfigException 주소, 계정, 비밀번호 중 하나가 없을 때 */
    public static Connection open() throws SQLException {
        return DriverManager.getConnection(
                AppConfig.require(Setting.DB_URL),
                AppConfig.require(Setting.DB_USER),
                AppConfig.require(Setting.DB_PASSWORD));
    }
}
