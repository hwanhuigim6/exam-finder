package com.examfinder.service;

/** 입력은 맞지만 지금 저장된 자료와 부딪치는 경우 (같은 기간이 이미 있음, 개수 한도). REST에서는 409로 바뀐다. */
public class ConflictException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String code;

    public ConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
