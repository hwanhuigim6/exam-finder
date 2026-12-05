package com.examfinder.model;

import java.time.LocalDate;
import java.util.List;

/**
 * 시험 단계 하나: 접수 기간, 시험 기간, 발표일을 한 벌씩 가진 시험 (PLAN.md 6.1).
 * 예: 정보처리기사 2026년 1회 필기, 공인중개사 37회 2차.
 *
 * @param round 회차 (API의 implSeq)
 * @param name 단계 이름: 기술자격은 "필기", "실기", 전문자격은 "1차", "2차", "면접" 등. 읽지 못하면 "시험"
 * @param practical 기술자격의 실기인가. 실기는 시험 기간 중 하루만 보는 종목이 있고, 최종 발표일이 종목마다 달라
 *                  화면에 주의 문구를 붙인다
 * @param registrations 원서접수 기간. 한 회차에 두 번(빈자리 추가접수) 있을 수 있어 목록이다. 날짜 순서
 * @param registrationMerged API가 정기 접수 시작부터 빈자리 추가접수 끝까지를 한 기간으로 준 단계인가 (기술자격 실기, 전문자격).
 *                           그 사이에는 접수할 수 없는 날이 있다 [확인: PLAN.md 7.1의 8번]
 * @param exam 시험 기간. 날짜가 비어 있으면 start, end가 null
 * @param announce 합격 발표일. 없으면 null
 */
public record ExamStage(int year, int round, String name, boolean practical, List<DateRange> registrations,
        boolean registrationMerged, DateRange exam, LocalDate announce) {
}
