package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 전국 초·중·고 학교 위치 DTO (공공데이터포털 전국초중등학교위치표준데이터).
 *
 * <p>부동산 지도의 <b>학군</b> 레이어가 쓴다. 원천이 위도·경도를 함께 주므로
 * 아파트 단지와 달리 지오코딩이 필요 없다.
 *
 * <p><b>`rawJson` 을 함께 담는다.</b> 표준데이터는 항목이 조용히 늘거나 이름이 바뀐다 —
 * 응답 한 건을 통째로 저장해 두면 다시 받지 않고 칸을 늘릴 수 있다
 * (`map.convenience_store` 도 같은 이유로 `raw` 를 들고 있다).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SchoolInfoDto {

    private String schoolId;        // 학교ID (기본키)
    private String schoolNm;        // 학교명
    private String schoolLevel;     // 학교급구분 (초등학교/중학교/고등학교/특수학교…)
    private String establishType;   // 설립형태 (공립/사립…)
    private String mainBranch;      // 본교/분교 구분
    private String operationState;  // 운영상태 (운영/폐교…)

    private String lnmadr;          // 소재지 지번주소
    private String rdnmadr;         // 소재지 도로명주소
    private String edofcNm;         // 시도교육청명
    private String sprtEdofcNm;     // 교육지원청명

    private String establishDate;   // 설립일자 (yyyy-MM-dd, 못 읽으면 null)
    private String referenceDate;   // 데이터 기준일자 (yyyy-MM-dd, 못 읽으면 null)

    private Double lat;             // 위도 (WGS84)
    private Double lon;             // 경도 (WGS84)

    private String rawJson;         // 원천 응답 한 건(JSON 문자열) → jsonb 로 저장
}
