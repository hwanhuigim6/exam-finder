package com.examfinder.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.junit.jupiter.api.Test;

import com.examfinder.config.AppConfig.Setting;

class AppConfigTest {

    @Test
    void 환경변수가_파일보다_먼저다() {
        Properties file = props("db.user", "root");
        Map<String, String> env = Map.of("EXAM_DB_USER", "app");
        assertEquals(Optional.of("app"), AppConfig.resolve(Setting.DB_USER, env, file));
    }

    @Test
    void 환경변수가_없거나_비면_파일을_쓴다() {
        Properties file = props("db.user", "root");
        assertEquals(Optional.of("root"), AppConfig.resolve(Setting.DB_USER, Map.of(), file));
        assertEquals(Optional.of("root"), AppConfig.resolve(Setting.DB_USER, Map.of("EXAM_DB_USER", "  "), file));
    }

    @Test
    void 둘_다_비면_없는_것으로_본다() {
        // 제출하는 app.properties처럼 "db.password=" 로 비워 둔 경우
        Properties file = props("db.password", "");
        assertTrue(AppConfig.resolve(Setting.DB_PASSWORD, Map.of(), file).isEmpty());
    }

    @Test
    void 값의_앞뒤_공백은_지우지_않는다() {
        Map<String, String> env = Map.of("EXAM_DB_PASSWORD", " pw ");
        assertEquals(Optional.of(" pw "), AppConfig.resolve(Setting.DB_PASSWORD, env, new Properties()));
    }

    @Test
    void 지난_과제의_환경변수_이름은_읽지_않는다() {
        Map<String, String> env = Map.of("DB_PASSWORD", "old");
        assertTrue(AppConfig.resolve(Setting.DB_PASSWORD, env, new Properties()).isEmpty());
    }

    private static Properties props(String key, String value) {
        Properties p = new Properties();
        p.setProperty(key, value);
        return p;
    }
}
