package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 오피스텔 매매 실거래 정보 DTO (estate.offi_trade)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OffiTradesInfoDto implements Serializable {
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
    private Long dealAmount;
    private String dealingGbn;
    private String cdealType;
    private String cdealDay;
    private String estateAgentSggNm;
    private String slerGbn;
    private String buyerGbn;
    private String createdAt;
}
