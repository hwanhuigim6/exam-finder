package com.examfinder.dao;

import java.sql.SQLException;

/**
 * DB 오류를 사용자가 다음에 할 일을 알 수 있는 문장으로 바꾼다.
 * 교수님 PC에서 처음 실행할 때 흔한 경우(DB를 안 만듦, 비밀번호 틀림, MySQL 꺼짐)를 구별한다.
 * 오류 원문에는 내부 정보가 들어갈 수 있으므로 화면에는 이 문장만 보여 주고 원문은 서버 로그에 남긴다.
 */
public final class DbErrors {

    // MySQL 오류 번호: https://dev.mysql.com/doc/mysql-errors/8.0/en/server-error-reference.html
    static final int UNKNOWN_DATABASE = 1049;
    static final int NO_SUCH_TABLE = 1146;
    static final int ACCESS_DENIED = 1045;
    public static final int DUPLICATE_ENTRY = 1062;

    private DbErrors() {
    }

    public static String userMessage(SQLException e) {
        int code = e.getErrorCode();
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        if (code == UNKNOWN_DATABASE) {
            return "exam_finder 데이터베이스가 없습니다. MySQL Workbench에서 sql/exam_finder.sql을 실행한 뒤 새로고침하세요.";
        }
        if (code == NO_SUCH_TABLE) {
            return "필요한 테이블이 없습니다. MySQL Workbench에서 sql/exam_finder.sql을 다시 실행한 뒤 새로고침하세요.";
        }
        if (code == ACCESS_DENIED || state.equals("28000")) {
            return "MySQL 계정이나 비밀번호가 맞지 않습니다. 환경변수 EXAM_DB_USER·EXAM_DB_PASSWORD 또는 app.properties의 db.user·db.password를 확인하세요.";
        }
        if (state.startsWith("08")) {
            return "MySQL에 연결하지 못했습니다. MySQL이 켜져 있는지, 주소(EXAM_DB_URL 또는 db.url)가 맞는지 확인하세요.";
        }
        return "DB 오류로 처리하지 못했습니다. 잠시 후 다시 시도하세요. 자세한 내용은 서버 로그에 남겼습니다.";
    }

    /** 연결이나 설정 문제처럼 다시 시도해도 같은 결과일 오류인가. REST 응답에서 503과 500을 나누는 데 쓴다. */
    public static boolean isSetupProblem(SQLException e) {
        int code = e.getErrorCode();
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        return code == UNKNOWN_DATABASE || code == NO_SUCH_TABLE || code == ACCESS_DENIED
                || state.equals("28000") || state.startsWith("08");
    }
}
