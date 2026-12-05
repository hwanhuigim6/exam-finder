package com.examfinder.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 앱 설정. 환경변수가 있으면 환경변수를, 없으면 src/main/resources/app.properties를 쓴다 (PLAN.md 3.4).
 * 개발자는 환경변수만 쓰고, 교수님은 파일에 비밀번호 한 줄만 적으시면 된다.
 * 값은 어디에도 출력하지 않는다. 로그와 화면에는 이름만 쓴다.
 */
public final class AppConfig {

    private static final Logger LOG = Logger.getLogger(AppConfig.class.getName());
    private static final String FILE_NAME = "app.properties";

    /** 설정 항목. 환경변수 이름 앞에 EXAM_을 붙인 이유: 이 PC에 지난 과제의 DB_URL 등이 이미 있어 섞이지 않게 하려고. */
    public enum Setting {
        DB_URL("EXAM_DB_URL", "db.url", "MySQL 주소"),
        DB_USER("EXAM_DB_USER", "db.user", "MySQL 계정"),
        DB_PASSWORD("EXAM_DB_PASSWORD", "db.password", "MySQL 비밀번호"),
        API_KEY("EXAM_API_KEY", "api.key", "공공데이터포털 인증키");

        private final String envName;
        private final String propertyKey;
        private final String label;

        Setting(String envName, String propertyKey, String label) {
            this.envName = envName;
            this.propertyKey = propertyKey;
            this.label = label;
        }

        public String envName() {
            return envName;
        }

        public String propertyKey() {
            return propertyKey;
        }

        public String label() {
            return label;
        }
    }

    private static final Properties FILE = loadFile();

    private AppConfig() {
    }

    public static Optional<String> get(Setting setting) {
        return resolve(setting, System.getenv(), FILE);
    }

    /** @throws MissingConfigException 환경변수와 파일 모두 비어 있을 때 */
    public static String require(Setting setting) {
        return get(setting).orElseThrow(() -> new MissingConfigException(setting));
    }

    public static List<Setting> missing() {
        return Arrays.stream(Setting.values()).filter(s -> get(s).isEmpty()).toList();
    }

    /**
     * 환경변수 → 파일 순서로 찾는다. 빈 값은 없는 것으로 본다.
     * 비밀번호 앞뒤 공백이 의미 있을 수 있으므로 값 자체는 trim 하지 않는다.
     */
    static Optional<String> resolve(Setting setting, Map<String, String> env, Properties file) {
        String fromEnv = env.get(setting.envName());
        if (fromEnv != null && !fromEnv.isBlank()) {
            return Optional.of(fromEnv);
        }
        String fromFile = file.getProperty(setting.propertyKey());
        if (fromFile != null && !fromFile.isBlank()) {
            return Optional.of(fromFile);
        }
        return Optional.empty();
    }

    /** Properties.load(InputStream)은 ISO-8859-1로 읽으므로, 한글 주석이 깨지지 않게 UTF-8 Reader로 읽는다. */
    private static Properties loadFile() {
        Properties props = new Properties();
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream(FILE_NAME)) {
            if (in == null) {
                LOG.warning(FILE_NAME + "을 찾지 못했습니다. 환경변수만 사용합니다.");
                return props;
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
        } catch (IOException e) {
            LOG.log(Level.WARNING, FILE_NAME + "을 읽지 못했습니다. 환경변수만 사용합니다.", e);
        }
        return props;
    }
}
