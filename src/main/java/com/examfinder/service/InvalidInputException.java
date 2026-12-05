package com.examfinder.service;

/** 사용자가 고쳐서 다시 보내야 하는 입력 오류. REST에서는 400으로 바뀐다. */
public class InvalidInputException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String code;

    public InvalidInputException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** 화면 코드가 구별할 수 있는 영문 오류 코드 (예: INVALID_PERIOD) */
    public String code() {
        return code;
    }
}
