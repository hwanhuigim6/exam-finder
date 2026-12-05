package com.examfinder.dao;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;

class DbErrorsTest {

    @Test
    void DB를_만들지_않았으면_SQL_파일을_실행하라고_한다() {
        SQLException e = new SQLException("Unknown database 'exam_finder'", "42000", 1049);
        assertTrue(DbErrors.userMessage(e).contains("sql/exam_finder.sql"));
        assertTrue(DbErrors.isSetupProblem(e));
    }

    @Test
    void 비밀번호가_틀리면_설정_이름을_알려_준다() {
        SQLException e = new SQLException("Access denied for user", "28000", 1045);
        assertTrue(DbErrors.userMessage(e).contains("EXAM_DB_PASSWORD"));
    }

    @Test
    void 연결하지_못하면_MySQL이_켜져_있는지_묻는다() {
        SQLException e = new SQLException("Communications link failure", "08S01", 0);
        assertTrue(DbErrors.userMessage(e).contains("MySQL이 켜져 있는지"));
        assertTrue(DbErrors.isSetupProblem(e));
    }

    @Test
    void 그_밖의_오류는_원문을_보여_주지_않는다() {
        SQLException e = new SQLException("Deadlock found when trying to get lock", "40001", 1213);
        String message = DbErrors.userMessage(e);
        assertFalse(message.contains("Deadlock"));
        assertFalse(DbErrors.isSetupProblem(e));
    }
}
