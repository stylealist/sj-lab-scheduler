package com.example.scheduler.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 단독·다가구 매매 실거래 정보 DTO (estate.sh_trade)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShTradesInfoDto implements Serializable {
    private Long id;
    private String sggCd;
    private String umdNm;
    private String jibun;
    private String houseType;
    private Integer buildYear;
    private BigDecimal totalFloorAr;
    private BigDecimal plottageAr;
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
