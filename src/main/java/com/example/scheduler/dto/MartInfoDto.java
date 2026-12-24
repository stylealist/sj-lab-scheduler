package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 전국 대규모 · 준대규모점포 DTO (행정안전부_생활_대규모점포 조회서비스).
 *
 * <p>부동산 임장노트 지도의 <b>생활·편의</b> 묶음에서 대형마트 · 백화점 · 복합쇼핑몰 ·
 * 쇼핑센터 · 준대규모점포(SSM)를 표시할 때 사용한다.
 *
 * <p>원천 좌표({@code CRD_INFO_X}, {@code CRD_INFO_Y})는 Bessel 중부원점 TM(EPSG:5174)이며,
 * 비어 있는 행은 수집 시 Kakao 주소/키워드 지오코딩으로 {@code lon}/{@code lat}(EPSG:4326)을 보완한다.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MartInfoDto {

    private String mngNo;           // 기본키 — 인허가 관리번호(MNG_NO)
    private String bplcNm;          // 사업장명(BPLC_NM)
    private String storSeNm;        // 점포구분명(대규모점포 / 준대규모점포)
    private String bzstatSeNm;      // 업태구분명(대형마트 / 백화점 / 복합쇼핑몰 / 쇼핑센터 …)
    private String salsSttsCd;      // 영업상태코드(01: 영업/정상)
    private String salsSttsNm;      // 영업상태명
    private String dtlSalsSttsNm;   // 상세영업상태명(정상영업 / 영업개시전 …)

    private Double lctnArea;        // 소재지면적(㎡)
    private String rdnmadr;         // 소재지 도로명주소
    private String lnmadr;          // 소재지 지번주소
    private String phoneNumber;     // 전화번호
    private String lcpmtYmd;        // 인허가일자

    private Double tmX;             // 원천 X좌표 (EPSG:5174)
    private Double tmY;             // 원천 Y좌표 (EPSG:5174)
    private Double lat;             // 위도 (WGS84 — 결측 시 Kakao 지오코딩)
    private Double lon;             // 경도 (WGS84 — 결측 시 Kakao 지오코딩)

    private String referenceDate;   // 최종 갱신일자 (yyyy-MM-dd)
    private String rawJson;         // 원천 응답 한 건(JSON 문자열) → jsonb 로 저장
}
