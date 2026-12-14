package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 전국 어린이집 DTO (공공데이터포털 전국어린이집표준데이터).
 *
 * <p>부동산 지도의 <b>보육</b> 레이어와 단지 상세의 "주변 환경" 이 쓴다. 학교·공원과 마찬가지로
 * 원천이 위도·경도를 함께 주므로 지오코딩이 필요 없다.
 *
 * <p><b>정원과 현원을 함께 담는다</b> — 이 데이터의 값어치는 "가까운 곳이 있는가" 보다
 * <b>"자리가 있는가"</b> 에 있다(대기가 긴 동네는 아이 키우는 집이 집을 못 고른다).
 *
 * <p><b>항목의 영문 이름은 포털 명세에 적혀 있지 않다</b>(2026-12-10 확인 — 한글 이름만 공개).
 * 그래서 적재 코드가 후보 이름을 여러 개 늘어놓고 먼저 맞는 것을 쓰고, 한 건도 못 읽으면
 * <b>실제 항목 이름을 로그에 찍고 멈춘다</b> — 공원에서 겪은 "값만 조용히 비는" 일을 막는다.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DaycareInfoDto {

    private String daycareId;       // 기본키 — 수집기가 "이름@위도,경도" 로 만든다(원천에 고유번호가 없다)
    private String daycareNm;       // 어린이집명
    private String daycareSe;       // 유형구분 (국공립/민간/가정/직장…)
    private String operStatus;      // 운영현황 (정상/휴지/폐지)

    private String rdnmadr;         // 주소
    private String zipCode;         // 우편번호
    private String phoneNumber;     // 전화번호
    private String homepageUrl;     // 홈페이지 주소

    private Integer capacityCnt;    // 정원수
    private Integer currentCnt;     // 현원수
    private Integer roomCnt;        // 보육실수
    private Integer playgrndCnt;    // 놀이터수
    private Integer cctvCnt;        // CCTV 설치수
    private Integer teacherCnt;     // 보육교직원수

    private String busYn;           // 통학차량 운영여부
    private String athrzDate;       // 인가일자 (yyyy-MM-dd, 못 읽으면 null)
    private String referenceDate;   // 데이터 기준일자 (yyyy-MM-dd, 못 읽으면 null)

    private Double lat;             // 위도 (WGS84)
    private Double lon;             // 경도 (WGS84)

    private String rawJson;         // 원천 응답 한 건(JSON 문자열) → jsonb 로 저장
}
