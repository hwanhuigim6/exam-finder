package com.examfinder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.examfinder.external.ExternalApiException;
import com.examfinder.external.QualExamParser;
import com.examfinder.model.ExamSchedule;

/** src/test/resources/samples/의 실제 API 응답(2026-12-05에 받음)을 읽는 테스트 도우미. */
public final class Samples {

    private Samples() {
    }

    public static String text(String name) {
        try (InputStream in = Samples.class.getClassLoader().getResourceAsStream("samples/" + name)) {
            if (in == null) {
                throw new IllegalStateException("샘플 없음: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<ExamSchedule> rows(String name) {
        try {
            return QualExamParser.parse(200, text(name)).items();
        } catch (ExternalApiException e) {
            throw new IllegalStateException(e);
        }
    }
}
