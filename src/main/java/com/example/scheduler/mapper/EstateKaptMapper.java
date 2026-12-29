package com.example.scheduler.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 공동주택 단지 기본 정보(K-apt) — {@code estate.apt_kapt}(2026-12-28).
 * 표 정의는 {@code sj-lab/db/estate/estate_apt_kapt.sql}(DDL 은 담당자 실행).
 */
@Mapper
public interface EstateKaptMapper {

    /** 표가 있는지(없으면 수집기가 500 대신 "표 없음" 으로 답한다). */
    int existsKaptTable();

    /** 단지 목록을 넣거나 이름 · 주소 조각을 고친다. 새로 들어온 행 수를 돌려준다. */
    List<Boolean> upsertKaptList(@Param("list") List<Map<String, Object>> list);

    /** 기본 정보를 받을 단지(아직 · 실패, 다섯 번 넘게 실패한 것은 뺀다). */
    List<String> selectKaptForBasis(@Param("limit") int limit, @Param("sggCd") String sggCd);

    int updateKaptBasis(Map<String, Object> row);

    int markKaptBasis(@Param("kaptCode") String kaptCode, @Param("status") String status,
                      @Param("error") String error);

    /** 상세 정보를 받을 단지(기본 정보를 받은 것만). */
    List<String> selectKaptForDetail(@Param("limit") int limit, @Param("sggCd") String sggCd);

    int updateKaptDetail(Map<String, Object> row);

    int markKaptDetail(@Param("kaptCode") String kaptCode, @Param("status") String status,
                       @Param("error") String error);

    /** 맞추기를 돌릴 시군구 목록. */
    List<String> selectKaptSggList(@Param("onlyUnmatched") boolean onlyUnmatched);

    List<Map<String, Object>> selectKaptForMatch(@Param("sggCd") String sggCd);

    List<Map<String, Object>> selectComplexForMatch(@Param("sggCd") String sggCd);

    int updateKaptMatch(@Param("kaptCode") String kaptCode, @Param("aptSeq") String aptSeq,
                        @Param("method") String method);

    Map<String, Object> selectKaptStats();
}
