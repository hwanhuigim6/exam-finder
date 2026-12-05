package com.examfinder.external;

/**
 * 시험일정 API를 부르지 못했거나 응답을 읽지 못했을 때.
 * 메시지는 서버 로그용이고 인증키를 담지 않는다. 사용자에게는 Kind의 문장을 보여 준다 (PLAN.md 7.1 오류 응답).
 * 받아 둔 예전 일정이 있을 때 "○월 ○일에 받은 일정을 보여 줍니다"를 덧붙이는 일은 화면이 한다.
 */
public class ExternalApiException extends Exception {

    private static final long serialVersionUID = 1L;

    /** 실패 종류. 이름이 exam_fetch.last_error, schedule_watch.last_error에 저장된다. */
    public enum Kind {
        /** 포털 오류 22: 하루 호출 한도를 넘음 */
        QUOTA_EXCEEDED("오늘은 새 일정을 더 받을 수 없습니다 (하루 호출 한도)."),
        /** 포털 오류 20, 30, 31: 키가 없거나 틀리거나 만료됨. 원인은 서버 로그에만 남긴다 */
        KEY_REJECTED("지금은 새 일정을 받을 수 없습니다 (서버의 인증키 설정 문제)."),
        /** 시간 초과, 연결 실패, 그 밖의 오류 코드 */
        UNAVAILABLE("일정을 받지 못했습니다. 잠시 후 다시 시도하세요."),
        /** 응답 모양이 문서와 다름 (날짜 형식 등) */
        BAD_RESPONSE("받은 일정을 읽지 못했습니다. 잠시 후 다시 시도하세요.");

        private final String userMessage;

        Kind(String userMessage) {
            this.userMessage = userMessage;
        }

        public String userMessage() {
            return userMessage;
        }

        /** DB에 저장된 이름을 되돌린다. 모르는 이름이면 UNAVAILABLE로 본다. */
        public static Kind fromStored(String name) {
            for (Kind kind : values()) {
                if (kind.name().equals(name)) {
                    return kind;
                }
            }
            return UNAVAILABLE;
        }
    }

    private final Kind kind;

    public ExternalApiException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public ExternalApiException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
