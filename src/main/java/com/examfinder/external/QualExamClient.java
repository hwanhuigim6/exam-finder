package com.examfinder.external;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import com.examfinder.config.AppConfig;
import com.examfinder.config.AppConfig.Setting;
import com.examfinder.external.ExternalApiException.Kind;
import com.examfinder.model.ExamSchedule;

/**
 * 한국산업인력공단 국가자격 시험일정 조회 API를 부른다 (PLAN.md 7.1).
 * 인증키는 요청 주소에만 넣는다. 로그에 주소를 남길 때는 키를 ****로 가린다.
 * 다 쓰면 close로 HttpClient의 스레드를 끝낸다. 그러지 않으면 Tomcat이 앱을 내릴 때 스레드가 남았다고 경고한다 [가정].
 */
public class QualExamClient implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(QualExamClient.class.getName());

    private static final String URL = "https://apis.data.go.kr/B490007/qualExamSchd/getQualExamSchdList";

    /** 한 페이지 최대 행 수. 50을 넘길 수 없다 [참고: PLAN.md 7.1]. */
    private static final int PAGE_SIZE = 50;

    /** 정보처리기사 1년치가 6행, 한식조리기능사가 41행이다. 10페이지(500행)를 넘으면 응답이 이상한 것으로 본다. */
    private static final int MAX_PAGES = 10;

    // 담기 버튼을 누른 사람이 기다리는 시간이므로 길게 두지 않는다 [가정: 실제 응답 시간은 로그로 확인한다].
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * 한 자격증의 한 해 일정을 모두 받는다. 페이지가 여러 개면 totalCount만큼 이어서 받는다.
     *
     * @throws com.examfinder.config.MissingConfigException 인증키가 설정되지 않았을 때
     */
    public List<ExamSchedule> fetchYear(int year, String qualgbCd, String jmCd) throws ExternalApiException {
        List<ExamSchedule> rows = new ArrayList<>();
        for (int pageNo = 1; pageNo <= MAX_PAGES; pageNo++) {
            QualExamParser.Page page = request(year, qualgbCd, jmCd, PAGE_SIZE, pageNo);
            rows.addAll(page.items());
            if (rows.size() >= page.totalCount() || page.items().isEmpty()) {
                return rows;
            }
        }
        throw new ExternalApiException(Kind.BAD_RESPONSE, "페이지가 " + MAX_PAGES + "개를 넘음: " + jmCd + " " + year);
    }

    /** 자격구분·연도의 전체 일정 건수만 본다 (하루 1번 새 일정 확인, PLAN.md 6.5). 응답은 450바이트 안팎이다. */
    public int totalCount(int year, String qualgbCd) throws ExternalApiException {
        return request(year, qualgbCd, null, 1, 1).totalCount();
    }

    private QualExamParser.Page request(int year, String qualgbCd, String jmCd, int rows, int pageNo)
            throws ExternalApiException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("serviceKey", AppConfig.require(Setting.API_KEY));
        params.put("numOfRows", String.valueOf(rows));
        params.put("pageNo", String.valueOf(pageNo));
        params.put("dataFormat", "json");
        params.put("implYy", String.valueOf(year));
        params.put("qualgbCd", qualgbCd);
        if (jmCd != null) {
            params.put("jmCd", jmCd);
        }
        String query = params.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String logUrl = URL + "?" + query.replaceFirst("serviceKey=[^&]*", "serviceKey=****");

        HttpRequest request = HttpRequest.newBuilder(URI.create(URL + "?" + query))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();
        long started = System.nanoTime();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // 시간 초과(HttpTimeoutException)도 IOException이다
            throw new ExternalApiException(Kind.UNAVAILABLE, "연결 실패: " + e + " " + logUrl, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalApiException(Kind.UNAVAILABLE, "요청 중 중단됨 " + logUrl, e);
        }
        long millis = (System.nanoTime() - started) / 1_000_000;
        LOG.info("시험일정 API " + response.statusCode() + " " + millis + "ms " + logUrl);
        try {
            return QualExamParser.parse(response.statusCode(), response.body());
        } catch (ExternalApiException e) {
            throw new ExternalApiException(e.kind(), e.getMessage() + " " + logUrl, e);
        }
    }

    @Override
    public void close() {
        http.close();
    }
}
