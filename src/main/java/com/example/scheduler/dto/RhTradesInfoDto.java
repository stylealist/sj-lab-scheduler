package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 연립·다세대(빌라) 매매 실거래 정보 DTO (estate.rh_trade)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RhTradesInfoDto implements Serializable {
    private Long id;
    private String sggCd;
    private String umdNm;
    private String jibun;
    private String mhouseNm;
    private String houseType;
    private Integer buildYear;
    private BigDecimal excluUseAr;
    private BigDecimal landAr;
    private Integer floor;
    private Integer dealYear;
    private Integer dealMonth;
    private Integer dealDay;
    private Long dealAmount;
    private String dealingGbn;
    private String cdealType;
    private String cdealDay;
    private String rgstDate;
    private String estateAgentSggNm;
    private String slerGbn;
    private String buyerGbn;
    private String createdAt;
}
