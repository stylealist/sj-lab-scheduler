package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 전국 전통시장 DTO (공공데이터포털 전국전통시장표준데이터).
 *
 * <p>부동산 지도의 <b>생활·편의</b> 묶음이 쓴다. 장을 보는 곳 가운데 <b>전국을 덮는 공개
 * 데이터는 이것뿐</b>이다 — 대형마트·백화점은 지자체가 저마다 올려 전국을 모으면 조각난다
 * (2026-12-10 확인).
 *
 * <p>점포 수 · 취급 품목 · 주차장 여부를 함께 담는다. 상설시장과 닷새마다 서는 장을
 * 같은 점으로 보여 주면 "여기서 장을 볼 수 있는가" 를 알 수 없어 <b>개설 주기</b>도 담는다.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketInfoDto {

    private String marketId;        // 기본키 — 수집기가 "이름@위도,경도" 로 만든다(원천에 고유번호가 없다)
    private String marketNm;        // 시장명
    private String marketSe;        // 시장 유형 (상설/정기/상점가…)
    private String estblCycle;      // 개설 주기 (상설 · 5일 · 매월 …)

    private String rdnmadr;         // 소재지 도로명주소
    private String lnmadr;          // 소재지 지번주소

    private Integer storCnt;        // 점포 수
    private String trtmntPrdlst;    // 취급 품목
    private String useGcct;         // 온누리상품권 사용 여부
    private String toiletYn;        // 공중화장실 보유 여부
    private String parkingYn;       // 주차장 보유 여부
    private String estblYear;       // 개설 연도

    private String phoneNumber;     // 전화번호
    private String homepageUrl;     // 홈페이지 주소
    private String insttNm;         // 제공기관명(어느 지자체가 올린 자료인지)

    private String referenceDate;   // 데이터 기준일자 (yyyy-MM-dd, 못 읽으면 null)

    private Double lat;             // 위도 (WGS84)
    private Double lon;             // 경도 (WGS84)

    private String rawJson;         // 원천 응답 한 건(JSON 문자열) → jsonb 로 저장
}
