package com.example.scheduler.service;

import com.example.scheduler.dto.BusCityInfoDto;

import java.util.List;
import java.util.Map;

public interface ApisDataService {
    int insertApisBusCityInfo(List<Map<String,Object>> item) throws Exception;
    int insertApisBusRouteInfo(List<Map<String,Object>> item) throws Exception;
    List<BusCityInfoDto> selectApisBusCityInfo() throws Exception;
    int insertBusStopLocations(List<Map<String,Object>> item) throws Exception;
    int insertPharmacy(List<Map<String,Object>> item) throws Exception;
    int insertHospital(List<Map<String,Object>> item) throws Exception;
    int insertAptTrades(List<Map<String,Object>> item) throws Exception;
    int insertAptRents(List<Map<String,Object>> item) throws Exception;
    int insertOffiTrades(List<Map<String,Object>> item) throws Exception;
    int insertOffiRents(List<Map<String,Object>> item) throws Exception;
    int insertRhTrades(List<Map<String,Object>> item) throws Exception;
    int insertRhRents(List<Map<String,Object>> item) throws Exception;
    int insertShTrades(List<Map<String,Object>> item) throws Exception;
    int insertShRents(List<Map<String,Object>> item) throws Exception;
    int insertFcltInfo(List<Map<String,Object>> item) throws Exception;

    /** 학교(초·중·고) 적재 — 부동산 지도의 학군 레이어가 읽는다. */
    int insertSchoolInfo(List<Map<String,Object>> item) throws Exception;

    /** 도시공원 적재 — 부동산 지도의 숲세권 레이어와 단지 "주변 환경" 이 읽는다. */
    int insertParkInfo(List<Map<String,Object>> item) throws Exception;

    /** 어린이집 적재 — 부동산 지도의 보육 레이어와 단지 "주변 환경" 이 읽는다. */
    int insertDaycareInfo(List<Map<String,Object>> item) throws Exception;

    /** 도서관 적재 — 부동산 지도의 교육 묶음이 읽는다. */
    int insertLibraryInfo(List<Map<String,Object>> item) throws Exception;

    /** 전통시장 적재 — 부동산 지도의 생활·편의 묶음이 읽는다. */
    int insertMarketInfo(List<Map<String,Object>> item) throws Exception;

    /** 대규모·준대규모점포(대형마트·백화점·복합쇼핑몰·SSM) 적재 — 부동산 지도의 생활·편의 묶음이 읽는다. */
    int insertMartInfo(List<Map<String,Object>> item) throws Exception;

}
