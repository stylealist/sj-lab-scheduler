package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 전국 도시공원 DTO (공공데이터포털 전국도시공원정보표준데이터).
 *
 * <p>부동산 지도의 <b>숲세권</b> 레이어와 단지 상세의 "주변 환경" 이 쓴다. 학교와 마찬가지로
 * 원천이 위도·경도를 함께 주므로 지오코딩이 필요 없다.
 *
 * <p><b>보유시설은 쪼개지 않고 글 그대로 담는다</b>(`놀이터+그네+시소…`). 지자체마다 적는 말이
 * 달라 코드로 가를 수 없고, 화면은 받은 글을 그대로 보여 주면 된다.
 *
 * <p><b>`rawJson` 을 함께 담는다.</b> 표준데이터는 항목이 조용히 늘거나 이름이 바뀐다 —
 * 응답 한 건을 통째로 저장해 두면 다시 받지 않고 칸을 늘릴 수 있다(`SchoolInfoDto` 와 같다).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParkInfoDto {

    private String parkId;          // 관리번호 (기본키). 비어 오면 수집기가 대체 키를 만든다
    private String parkNm;          // 공원명
    private String parkSe;          // 공원구분 (근린공원/어린이공원/소공원…)

    private String rdnmadr;         // 소재지 도로명주소
    private String lnmadr;          // 소재지 지번주소

    private Double parkAr;          // 공원면적 (㎡)

    private String mvmFclty;        // 보유시설 — 운동시설
    private String amsmtFclty;      // 보유시설 — 유희시설(놀이터)
    private String cnvnncFclty;     // 보유시설 — 편익시설
    private String cltrFclty;       // 보유시설 — 교양시설
    private String etcFclty;        // 보유시설 — 기타시설

    private String appnNtfcDate;    // 지정고시일 (yyyy-MM-dd, 못 읽으면 null)
    private String institutionNm;   // 관리기관명
    private String phoneNumber;     // 전화번호
    private String insttNm;         // 제공기관명(어느 지자체가 올린 자료인지)

    private String referenceDate;   // 데이터 기준일자 (yyyy-MM-dd, 못 읽으면 null)

    private Double lat;             // 위도 (WGS84)
    private Double lon;             // 경도 (WGS84)

    private String rawJson;         // 원천 응답 한 건(JSON 문자열) → jsonb 로 저장
}
