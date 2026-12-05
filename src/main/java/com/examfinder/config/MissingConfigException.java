package com.examfinder.config;

/** 필요한 설정이 없을 때. 메시지에는 설정 이름과 넣는 곳만 들어간다 (값은 없음). */
public class MissingConfigException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient AppConfig.Setting setting;

    public MissingConfigException(AppConfig.Setting setting) {
        super(setting.label() + " 설정이 없습니다. 환경변수 " + setting.envName()
                + "를 만들거나 src/main/resources/app.properties의 " + setting.propertyKey()
                + "= 뒤에 값을 적은 뒤 서버를 다시 시작하세요.");
        this.setting = setting;
    }

    public AppConfig.Setting getSetting() {
        return setting;
    }
}
