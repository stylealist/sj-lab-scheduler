package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 전국 도서관 DTO (공공데이터포털 전국도서관표준데이터).
 *
 * <p>부동산 지도의 <b>교육</b> 묶음이 쓴다. 같은 "도서관" 이라도 규모가 크게 다르므로
 * <b>장서 수와 좌석 수</b>를 함께 담는다 — 작은도서관 한 칸과 시립도서관을 같은 점으로
 * 보여 주면 알려 주는 바가 없다.
 *
 * <p>평일 운영시간과 휴관일도 담는다(명세의 항목 이름에 <b>오타가 있다</b> —
 * 닫는 시각이 `WEEKDAY_OPER_COLSE_HHMM` 이다. 적재 코드가 두 꼴을 함께 후보로 둔다).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LibraryInfoDto {

    private String libraryId;       // 기본키 — 수집기가 "이름@위도,경도" 로 만든다(원천에 고유번호가 없다)
    private String libraryNm;       // 도서관명
    private String librarySe;       // 도서관 구분 (공공/작은/전문…)

    private String ctprvnNm;        // 시도명
    private String signguNm;        // 시군구명
    private String rdnmadr;         // 소재지 도로명주소

    private String closeDay;        // 휴관일
    private String weekdayOpen;     // 평일 운영 시작시각
    private String weekdayClose;    // 평일 운영 종료시각

    private Integer seatCnt;        // 열람 좌석수
    private Integer bookCnt;        // 자료수 — 도서
    private Integer operInstttCnt;  // 자료수 — 연속간행물
    private Integer nonBookCnt;     // 자료수 — 비도서

    private String operInstitution; // 운영기관명
    private String phoneNumber;     // 전화번호
    private String homepageUrl;     // 홈페이지 주소

    private String referenceDate;   // 데이터 기준일자 (yyyy-MM-dd, 못 읽으면 null)

    private Double lat;             // 위도 (WGS84)
    private Double lon;             // 경도 (WGS84)

    private String rawJson;         // 원천 응답 한 건(JSON 문자열) → jsonb 로 저장
}
