package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 오피스텔 전월세 실거래 정보 DTO (estate.offi_rent)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OffiRentsInfoDto implements Serializable {
    private Long id;
    private String sggCd;
    private String sggNm;
    private String umdNm;
    private String jibun;
    private String offiNm;
    private Integer buildYear;
    private BigDecimal excluUseAr;
    private Integer floor;
    private Integer dealYear;
    private Integer dealMonth;
    private Integer dealDay;
    private Long deposit;
    private Long monthlyRent;
    private String contractTerm;
    private String contractType;
    private String useRRRight;
    private Long preDeposit;
    private Long preMonthlyRent;
    private String createdAt;
}
