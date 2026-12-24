package com.example.scheduler.service.impl;
import com.example.scheduler.dto.*;
import com.example.scheduler.mapper.ApisDataMapper;
import com.example.scheduler.service.ApisDataService;
import com.example.scheduler.util.DataTypeUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cglib.core.Local;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.example.scheduler.util.DataTypeUtil.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApisDataServiceImpl implements ApisDataService {
    private final ApisDataMapper mapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${apikey.kakao:}")
    private String kakaoApiKey;


    @Override
    @Transactional
    public int insertApisBusCityInfo(List<Map<String, Object>> item) throws Exception {
        List<BusCityInfoDto> dtos = mapToBusCityDtos(item);

        int inserted = mapper.insertApisBusCityInfo(dtos);

        System.out.println("Inserted rows: " + inserted);
        return inserted;
    }
    @Override
    @Transactional
    public int insertApisBusRouteInfo(List<Map<String, Object>> item) throws Exception {
        // 1) Map → DTO
        List<BusRouteInfoDto> dtos = mapToBusRouteDtos(item);
        if (dtos == null || dtos.isEmpty()) return 0;

        // 2) 대용량 대비: 5,000 행씩 분할(파라미터 한도 ~65k 보호)
        final int batchSize = 5000;
        int inserted = 0;

        for (int i = 0; i < dtos.size(); i += batchSize) {
            List<BusRouteInfoDto> chunk = dtos.subList(i, Math.min(i + batchSize, dtos.size()));

            // 3) Mapper 호출: INSERT ... ON CONFLICT DO NOTHING RETURNING route_id
            //    → 실제 삽입된 route_id 리스트만 반환됨(중복은 반환 X)
            List<String> insertedIds = mapper.insertApisBusRouteInfo(chunk); // @Param("list") 사용
            inserted += (insertedIds != null ? insertedIds.size() : 0);
        }

        System.out.println("Inserted rows: " + inserted);
        return inserted;
    }

    @Override
    @Transactional
    public List<BusCityInfoDto> selectApisBusCityInfo() throws Exception {
        return mapper.selectApisBusCityInfo();
    }

    @Override
    @Transactional
    public int insertBusStopLocations(List<Map<String, Object>> item) throws Exception {
        // 1) Map → DTO 변환
        List<BusStopInfoDto> dtos = mapToBusStopDtos(item);
        if (dtos == null || dtos.isEmpty()) return 0;

        // 2) 파라미터 한도 회피: 안전하게 5,000행씩 분할
        final int batchSize = 5000;
        int inserted = 0;

        for (int i = 0; i < dtos.size(); i += batchSize) {
            List<BusStopInfoDto> chunk = dtos.subList(i, Math.min(i + batchSize, dtos.size()));

            // 3) Mapper 호출 (RETURNING stop_code → 실제 삽입된 코드 목록 수)
            // 방법 A: @Param("list") 사용 시
            List<String> insertedCodes = mapper.insertApisBusStopInfo(chunk);

            // 방법 B: parameterType=map로 딱 맞추려면 아래처럼
            // List<String> insertedCodes = mapper.insertApisBusStopInfo(
            //         Collections.singletonMap("list", chunk));

            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
            System.out.println("Inserted rows: " + inserted);
        }
        mapper.insertApisBusStopInfoGeoJson();

        System.out.println("Inserted rows: " + inserted);
        return inserted; // ✅ 실제 삽입된 건수
    }

    @Override
    @Transactional
    public int insertPharmacy(List<Map<String, Object>> item) throws Exception {
        // 1) Map → DTO 변환
        List<PharmacyInfoDto> dtos = mapToPharmacyDtos(item);
        if (dtos == null || dtos.isEmpty()) return 0;

        // 2) 파라미터 한도 회피: 안전하게 5,000행씩 분할
        final int batchSize = 2000;
        int inserted = 0;

        for (int i = 0; i < dtos.size(); i += batchSize) {
            List<PharmacyInfoDto> chunk = dtos.subList(i, Math.min(i + batchSize, dtos.size()));

            // 3) Mapper 호출 (RETURNING stop_code → 실제 삽입된 코드 목록 수)
            // 방법 A: @Param("list") 사용 시
            List<String> insertedCodes = mapper.insertPharmacy(chunk);

            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
            System.out.println("Inserted rows: " + inserted);
        }
        mapper.insertApisPharmacyInfoGeoJson();

        System.out.println("Inserted rows: " + inserted);
        return inserted; // ✅ 실제 삽입된 건수
    }

    @Override
    @Transactional
    public int insertHospital(List<Map<String, Object>> item) throws Exception {
        // 1) Map → DTO 변환
        List<HospitalInfoDto> dtos = mapToHospitalDtos(item);
        if (dtos == null || dtos.isEmpty()) return 0;

        // 2) 파라미터 한도 회피: 안전하게 5,000행씩 분할
        final int batchSize = 2000;
        int inserted = 0;

        for (int i = 0; i < dtos.size(); i += batchSize) {
            List<HospitalInfoDto> chunk = dtos.subList(i, Math.min(i + batchSize, dtos.size()));

            // 3) Mapper 호출 (RETURNING stop_code → 실제 삽입된 코드 목록 수)
            // 방법 A: @Param("list") 사용 시
            List<String> insertedCodes = mapper.insertHospital(chunk);

            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
            System.out.println("Inserted rows: " + inserted);
        }
        mapper.insertApisHospitalInfoGeoJson();

        System.out.println("Inserted rows: " + inserted);
        return inserted; // ✅ 실제 삽입된 건수
    }

    @Override
    public int insertAptTrades(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        // 받아온 응답을 그대로 적재한다. 중복은 DB가 막는다
        // (estate.apt_trade 의 유니크 인덱스 ux_apt_trade_natural + 매퍼의 ON CONFLICT DO NOTHING).
        //
        // [2026-10-06 변경] 전에는 여기서 "오늘로부터 30일 안의 거래일"만 골라 넣고,
        // 그 날짜가 DB에 하나라도 있으면 그 날 전체를 건너뛰었다. 두 가지가 문제였다.
        //   1) 30일보다 오래된 달은 응답을 받아 와도 전부 버려져 백필이 아예 불가능했다
        //      (실측: 2026-05~08 은 API 가 데이터를 주는데도 적재 0건).
        //   2) 날짜 중복 검사(countAptTrades)가 시군구를 구분하지 않아, 한 구가 그 날짜를
        //      먼저 넣으면 나머지 구의 같은 날짜 데이터가 통째로 건너뛰어질 수 있었다.
        // 둘 다 중복을 막으려고 넣은 장치였는데, 지금은 유니크 인덱스가 정확히 그 일을 한다.
        // 전월세(insertAptRents)는 같은 이유로 이미 이 방식이다.
        List<AptTradesInfoDto> allDataToInsert = mapToAptTradesDtos(item);

        // [STEP 2] 모인 데이터가 하나도 없으면 종료
        if (allDataToInsert.isEmpty()) {
            System.out.println("저장할 새로운 데이터가 없습니다.");
            return 0;
        }

        // [STEP 3] 배치 Insert (모아둔 데이터를 500개씩 잘라서 저장)
        final int batchSize = 500;
        int inserted = 0;

        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<AptTradesInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));

            List<String> insertedCodes = mapper.insertAptTrades(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);

            System.out.println("Inserted rows (batch): " + (insertedCodes != null ? insertedCodes.size() : 0));
        }

        System.out.println("Total Inserted rows: " + inserted);
        return inserted;
    }
    @Override
    public int insertAptRents(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        // [변경] 날짜 계산 및 필터링 로직 제거 (초기 구축용)
        // 받아온 item을 바로 DTO로 변환하여 저장할 준비를 합니다.
        List<AptRentsInfoDto> allDataToInsert = mapToAptRentsDtos(item);

    /* --- 기존 로직 주석 처리 시작 (나중에 복구하세요) ---
    List<AptRentsInfoDto> allDataToInsert = new ArrayList<>();
    LocalDate today = LocalDate.now();
    int minusDay = 30;

    while (minusDay > 0) {
        // ... 날짜 계산 및 DB 중복 확인 로직 ...
        // ... filter 로직 때문에 과거 데이터가 다 걸러집니다 ...
    }
    --- 기존 로직 주석 처리 끝 --- */

        // [STEP 2] 저장할 데이터가 없으면 종료
        if (allDataToInsert.isEmpty()) {
            System.out.println("저장할 전월세 데이터가 없습니다.");
            return 0;
        }

        System.out.println(">> 강제 저장 시작: 총 " + allDataToInsert.size() + "건");

        // [STEP 3] 배치 Insert (500개씩 분할 저장) - 이건 그대로 유지해야 함
        final int batchSize = 500;
        int inserted = 0;

        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<AptRentsInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));

            // 매퍼 호출
            List<String> insertedCodes = mapper.insertAptRents(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);

            System.out.println("Inserted Rents rows (batch): " + (insertedCodes != null ? insertedCodes.size() : 0));
        }

        System.out.println("Total Inserted Rents rows: " + inserted);
        return inserted;
    }

    @Override
    public int insertOffiTrades(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<OffiTradesInfoDto> allDataToInsert = mapToOffiTradesDtos(item);
        if (allDataToInsert.isEmpty()) {
            return 0;
        }

        final int batchSize = 500;
        int inserted = 0;
        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<OffiTradesInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
            List<String> insertedCodes = mapper.insertOffiTrades(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
        }
        log.info("오피스텔 매매 적재: 입력 {}건 → 신규 {}건", allDataToInsert.size(), inserted);
        return inserted;
    }

    @Override
    public int insertOffiRents(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<OffiRentsInfoDto> allDataToInsert = mapToOffiRentsDtos(item);
        if (allDataToInsert.isEmpty()) {
            return 0;
        }

        final int batchSize = 500;
        int inserted = 0;
        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<OffiRentsInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
            List<String> insertedCodes = mapper.insertOffiRents(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
        }
        log.info("오피스텔 전월세 적재: 입력 {}건 → 신규 {}건", allDataToInsert.size(), inserted);
        return inserted;
    }

    @Override
    @Transactional
    public int insertRhTrades(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<RhTradesInfoDto> allDataToInsert = mapToRhTradesDtos(item);
        if (allDataToInsert.isEmpty()) return 0;

        allDataToInsert.sort(Comparator
                .comparing(RhTradesInfoDto::getSggCd, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhTradesInfoDto::getUmdNm, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhTradesInfoDto::getJibun, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhTradesInfoDto::getMhouseNm, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhTradesInfoDto::getDealYear, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(RhTradesInfoDto::getDealMonth, Comparator.nullsLast(Integer::compareTo)));

        mapper.setLocalSynchronousCommitOff();
        final int batchSize = 1200;
        int inserted = 0;
        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<RhTradesInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
            List<String> insertedCodes = mapper.insertRhTrades(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
        }
        log.info("연립·다세대 매매 적재: 입력 {}건 → 신규 {}건", allDataToInsert.size(), inserted);
        return inserted;
    }

    @Override
    @Transactional
    public int insertRhRents(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<RhRentsInfoDto> allDataToInsert = mapToRhRentsDtos(item);
        if (allDataToInsert.isEmpty()) return 0;

        allDataToInsert.sort(Comparator
                .comparing(RhRentsInfoDto::getSggCd, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhRentsInfoDto::getUmdNm, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhRentsInfoDto::getJibun, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhRentsInfoDto::getMhouseNm, Comparator.nullsLast(String::compareTo))
                .thenComparing(RhRentsInfoDto::getDealYear, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(RhRentsInfoDto::getDealMonth, Comparator.nullsLast(Integer::compareTo)));

        mapper.setLocalSynchronousCommitOff();
        final int batchSize = 1200;
        int inserted = 0;
        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<RhRentsInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
            List<String> insertedCodes = mapper.insertRhRents(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
        }
        log.info("연립·다세대 전월세 적재: 입력 {}건 → 신규 {}건", allDataToInsert.size(), inserted);
        return inserted;
    }

    @Override
    @Transactional
    public int insertShTrades(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<ShTradesInfoDto> allDataToInsert = mapToShTradesDtos(item);
        if (allDataToInsert.isEmpty()) return 0;

        allDataToInsert.sort(Comparator
                .comparing(ShTradesInfoDto::getSggCd, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShTradesInfoDto::getUmdNm, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShTradesInfoDto::getJibun, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShTradesInfoDto::getHouseType, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShTradesInfoDto::getDealYear, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(ShTradesInfoDto::getDealMonth, Comparator.nullsLast(Integer::compareTo)));

        mapper.setLocalSynchronousCommitOff();
        final int batchSize = 1200;
        int inserted = 0;
        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<ShTradesInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
            List<String> insertedCodes = mapper.insertShTrades(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
        }
        log.info("단독·다가구 매매 적재: 입력 {}건 → 신규 {}건", allDataToInsert.size(), inserted);
        return inserted;
    }

    @Override
    @Transactional
    public int insertShRents(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<ShRentsInfoDto> allDataToInsert = mapToShRentsDtos(item);
        if (allDataToInsert.isEmpty()) return 0;

        allDataToInsert.sort(Comparator
                .comparing(ShRentsInfoDto::getSggCd, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShRentsInfoDto::getUmdNm, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShRentsInfoDto::getHouseType, Comparator.nullsLast(String::compareTo))
                .thenComparing(ShRentsInfoDto::getBuildYear, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(ShRentsInfoDto::getDealYear, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(ShRentsInfoDto::getDealMonth, Comparator.nullsLast(Integer::compareTo)));

        mapper.setLocalSynchronousCommitOff();
        final int batchSize = 1200;
        int inserted = 0;
        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<ShRentsInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
            List<String> insertedCodes = mapper.insertShRents(chunk);
            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
        }
        log.info("단독·다가구 전월세 적재: 입력 {}건 → 신규 {}건", allDataToInsert.size(), inserted);
        return inserted;
    }

    @Override
    public int insertFcltInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        // [STEP 1] Map 데이터를 DTO 리스트로 변환
        List<FcltInfoDto> allDataToInsert = mapToFcltInfoDtos(item);

        // [STEP 1-1] API 응답 데이터 내 자체 중복 fclt_sn 제거 (DataTypeUtil 활용)
        allDataToInsert = DataTypeUtil.dedupeBy(allDataToInsert, FcltInfoDto::getFcltSn);

        // [STEP 2] 저장할 데이터가 없으면 종료
        if (allDataToInsert.isEmpty()) {
            log.info("저장할 공공시설 데이터가 없습니다.");
            return 0;
        }

        log.info(">> 공공시설 저장 시작: 총 " + allDataToInsert.size() + "건 (API 중복 제거 후)");

        // [STEP 3] 배치 Insert (500개씩 분할 저장)
        final int batchSize = 500;
        int inserted = 0;

        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
            List<FcltInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));

            // 매퍼 호출 (ON CONFLICT DO NOTHING으로 인해 신규 저장된 건수만 리턴됨)
            int batchInserted = mapper.insertFcltInfo(chunk);
            inserted += batchInserted;

            log.info("Inserted Facility rows (batch): " + batchInserted);
        }

        log.info("Total Inserted Facility rows: " + inserted);

        // [STEP 4] 데이터 적재 완료 후 GeoJSON 뷰 생성(또는 갱신) 실행
        try {
            mapper.createFcltInfoView();
            log.info(">> 공공시설 뷰(v_fclt_info) 생성/갱신 완료");
        } catch (Exception e) {
            log.error(">> 공공시설 뷰 생성 중 오류 발생: ", e);
            // 필요에 따라 예외를 던지거나 로그만 남길 수 있습니다.
        }
        return inserted;
    }
//    @Override
//    public int insertAptRents(List<Map<String, Object>> item) throws Exception {
//        if (item == null || item.isEmpty()) return 0;
//
//        // [중요] 전체 30일 치 전월세 데이터를 모을 바구니
//        List<AptRentsInfoDto> allDataToInsert = new ArrayList<>();
//
//        LocalDate today = LocalDate.now();
//        int minusDay = 30; // 30일 전부터 검사
//
//        // [STEP 1] 30일간 루프를 돌며 넣을 데이터를 수집
//        while (minusDay > 0) {
//            // 날짜 계산
//            LocalDate targetDate = today.minusDays(minusDay);
//            int targetYear = targetDate.getYear();
//            int targetMonth = targetDate.getMonthValue();
//            int targetDay = targetDate.getDayOfMonth();
//
//            minusDay--; // 루프 감소
//
//            // 1-1. DB에 해당 날짜 데이터가 있는지 확인 (중복 방지)
//            // [수정] Map 대신 DTO 객체 사용 (insertAptTrades와 동일한 방식)
//            AptRentsInfoDto checkDto = new AptRentsInfoDto();
//            checkDto.setDealYear(targetYear);
//            checkDto.setDealMonth(targetMonth);
//            checkDto.setDealDay(targetDay);
//
//            // 매퍼 호출 (파라미터로 DTO 전달)
//            int count = mapper.countAptRents(checkDto);
//
//            // [핵심] 데이터가 이미 있으면(count > 0) 건너뜀
//            if (count > 0) {
//                System.out.println(targetDate + " 전월세 데이터는 이미 존재하여 건너뜁니다.");
//                continue;
//            }
//
//            // 1-2. 전체 리스트(item)에서 해당 날짜 데이터만 필터링
//            List<Map<String, Object>> filteredItems = item.stream()
//                    .filter(map -> {
//                        int y = toInt(map.get("dealYear"));
//                        int m = toInt(map.get("dealMonth"));
//                        int d = toInt(map.get("dealDay"));
//                        return y == targetYear && m == targetMonth && d == targetDay;
//                    })
//                    .collect(Collectors.toList());
//
//            // 해당 날짜에 API 데이터도 없다면 다음 날짜로 진행
//            if (filteredItems.isEmpty()) {
//                continue;
//            }
//
//            // 1-3. Map -> DTO 변환 후 전체 바구니에 담기
//            List<AptRentsInfoDto> dailyDtos = mapToAptRentsDtos(filteredItems);
//            if (dailyDtos != null && !dailyDtos.isEmpty()) {
//                allDataToInsert.addAll(dailyDtos);
//            }
//        }
//
//        // [STEP 2] 저장할 데이터가 없으면 종료
//        if (allDataToInsert.isEmpty()) {
//            System.out.println("저장할 새로운 전월세 데이터가 없습니다.");
//            return 0;
//        }
//
//        // [STEP 3] 배치 Insert (500개씩 분할 저장)
//        final int batchSize = 500;
//        int inserted = 0;
//
//        for (int i = 0; i < allDataToInsert.size(); i += batchSize) {
//            List<AptRentsInfoDto> chunk = allDataToInsert.subList(i, Math.min(i + batchSize, allDataToInsert.size()));
//
//            // [수정] 리턴값이 List<String>이므로 size()를 체크해서 더해줌
//            List<String> insertedCodes = mapper.insertAptRents(chunk);
//
//            // null 체크 및 사이즈 합산
//            inserted += (insertedCodes != null ? insertedCodes.size() : 0);
//
//            System.out.println("Inserted Rents rows (batch): " + (insertedCodes != null ? insertedCodes.size() : 0));
//        }
//
//        System.out.println("Total Inserted Rents rows: " + inserted);
//        return inserted;
//    }

    private List<BusCityInfoDto> mapToBusCityDtos(List<Map<String, Object>> items) throws Exception {
        List<BusCityInfoDto> dtos = new ArrayList<>(items.size());

        for (Map<String, Object> m : items) {
            // 필수(PK) 키: city_code
            String cityCode = s(first(m, "CITY_CODE", "city_code", "citycode", "CITYCODE"));
            if (isBlank(cityCode)) continue;

            BusCityInfoDto dto = BusCityInfoDto.builder()
                    .resultCode(s(first(m, "RESULT_CODE", "result_code", "resultCode")))
                    .resultMsg(s(first(m, "RESULT_MSG", "result_msg", "resultMsg")))
                    .cityCode(cityCode)
                    .cityName(s(first(m, "CITY_NAME", "city_name", "cityname", "CITYNAME")))
                    .build();

            dtos.add(dto);
        }
        return dtos;
    }
    private List<BusStopInfoDto> mapToBusStopDtos(List<Map<String, Object>> items) throws Exception {
        List<BusStopInfoDto> dtos = new ArrayList<>(items.size());

        for (Map<String, Object> m : items) {
            // 필수(PK 비슷한 개념) 키: stop_code
            String stopCode = s(first(m, "STOP_CODE", "stop_code", "stopCode", "정류장번호"));
            if (isBlank(stopCode)) continue;

            BusStopInfoDto dto = BusStopInfoDto.builder()
                    .id(l(first(m, "ID", "id"))) // 시퀀스 값 (없을 수도 있음)

                    .cityMgmtName(s(first(m, "CITY_MGMT_NAME", "city_mgmt_name", "cityMgmtName", "관리도시명")))
                    .cityName(s(first(m, "CITY_NAME", "city_name", "cityName", "도시명")))
                    .cityCode(i(first(m, "CITY_CODE", "city_code", "cityCode", "도시코드")))
                    .mobileShortNo(i(first(m, "MOBILE_SHORT_NO", "mobile_short_no", "mobileShortNo", "모바일단축번호")))

                    .stopName(s(first(m, "STOP_NAME", "stop_name", "stopName", "정류장명")))
                    .stopCode(stopCode)

                    .lon(d(first(m, "LON", "lon", "longitude", "경도")))
                    .lat(d(first(m, "LAT", "lat", "latitude", "위도")))

                    .collectedOn(toLocalDate(first(m, "COLLECTED_ON", "collected_on", "collectedOn", "정보수집일")))

                    .createdAt(toLocalDateTime(first(m, "CREATED_AT", "created_at", "createdAt")))
                    .updatedAt(toLocalDateTime(first(m, "UPDATED_AT", "updated_at", "updatedAt")))
                    .build();

            dtos.add(dto);
        }
        return dtos;
    }
    @SuppressWarnings("unchecked")
    private List<BusRouteInfoDto> mapToBusRouteDtos(List<Map<String, Object>> items) {
        List<BusRouteInfoDto> dtos = new ArrayList<>(items.size());
        for (Map<String,Object> m : items) {
            String routeId  = s(first(m, "ROUTEID","routeid","routeId"));
            String cityCode = s(first(m, "CITYCODE","citycode","city_code"));
            if (isBlank(routeId) || isBlank(cityCode)) continue;

            dtos.add(BusRouteInfoDto.builder()
                    .cityCode(cityCode)
                    .cityName(s(first(m, "CITYNAME","cityname","city_name")))   // 응답에 없으면 null → 이후 조인/백필 가능
                    .routeId(routeId)
                    .routeNo(s(first(m, "ROUTENO","routeno","routeNo")))
                    .routeTp(s(first(m, "ROUTETP","routetp","routeTp")))
                    .startNodeNm(s(first(m, "STARTNODENM","startnodenm","startNodeNm")))
                    .endNodeNm(s(first(m, "ENDNODENM","endnodenm","endNodeNm")))
                    .startVehicleTime(toHHmm(first(m,"STARTVEHICLETIME","startvehicletime","startVehicleTime")))
                    .endVehicleTime(toHHmm(first(m,"ENDVEHICLETIME","endvehicletime","endVehicleTime")))
                    .build());
        }
        return dtos;
    }
    private List<PharmacyInfoDto> mapToPharmacyDtos(List<Map<String, Object>> items) throws Exception {
        List<PharmacyInfoDto> dtos = new ArrayList<>(items.size());

        for (Map<String, Object> m : items) {
            // 필수 키: hpid
            String hpid = s(first(m, "HPID", "hpid"));
            if (isBlank(hpid)) continue;

            PharmacyInfoDto dto = PharmacyInfoDto.builder()
                    .id(l(first(m, "ID", "id")))

                    .hpid(hpid)
                    .dutyName(s(first(m, "DUTY_NAME", "dutyName")))
                    .dutyAddr(s(first(m, "DUTY_ADDR", "dutyAddr")))
                    .dutyTel1(s(first(m, "DUTY_TEL1", "dutyTel1")))
                    .dutyFax(s(first(m, "DUTY_FAX", "dutyFax")))

                    .dutyTime1s(s(first(m, "DUTY_TIME1S", "dutyTime1s")))
                    .dutyTime1c(s(first(m, "DUTY_TIME1C", "dutyTime1c")))
                    .dutyTime2s(s(first(m, "DUTY_TIME2S", "dutyTime2s")))
                    .dutyTime2c(s(first(m, "DUTY_TIME2C", "dutyTime2c")))
                    .dutyTime3s(s(first(m, "DUTY_TIME3S", "dutyTime3s")))
                    .dutyTime3c(s(first(m, "DUTY_TIME3C", "dutyTime3c")))
                    .dutyTime4s(s(first(m, "DUTY_TIME4S", "dutyTime4s")))
                    .dutyTime4c(s(first(m, "DUTY_TIME4C", "dutyTime4c")))
                    .dutyTime5s(s(first(m, "DUTY_TIME5S", "dutyTime5s")))
                    .dutyTime5c(s(first(m, "DUTY_TIME5C", "dutyTime5c")))
                    .dutyTime6s(s(first(m, "DUTY_TIME6S", "dutyTime6s")))
                    .dutyTime6c(s(first(m, "DUTY_TIME6C", "dutyTime6c")))

                    .wgs84Lat(d(first(m, "WGS84_LAT", "wgs84Lat")))
                    .wgs84Lon(d(first(m, "WGS84_LON", "wgs84Lon")))

                    .postCdn1(s(first(m, "POST_CDN1", "postCdn1")))
                    .postCdn2(s(first(m, "POST_CDN2", "postCdn2")))
                    .rnum(s(first(m, "RNUM", "rnum")))

                    .collectedOn(toLocalDate(first(m, "COLLECTED_ON", "collected_on", "collectedOn")))
                    .createdAt(toLocalDateTime(first(m, "CREATED_AT", "created_at", "createdAt")))
                    .updatedAt(toLocalDateTime(first(m, "UPDATED_AT", "updated_at", "updatedAt")))
                    .build();

            dtos.add(dto);
        }
        return dtos;
    }
    private List<HospitalInfoDto> mapToHospitalDtos(List<Map<String, Object>> items) throws Exception {
        List<HospitalInfoDto> dtos = new ArrayList<>(items.size());

        for (Map<String, Object> m : items) {
            // 필수 키: hpid
            String hpid = s(first(m, "HPID", "hpid"));
            if (isBlank(hpid)) continue;

            HospitalInfoDto dto = HospitalInfoDto.builder()
                    .id(l(first(m, "ID", "id")))

                    .hpid(hpid)
                    .dutyName(s(first(m, "DUTY_NAME", "dutyName")))
                    .dutyAddr(s(first(m, "DUTY_ADDR", "dutyAddr")))
                    .dutyTel1(s(first(m, "DUTY_TEL1", "dutyTel1")))

                    .dutyDiv(s(first(m, "DUTY_DIV", "dutyDiv")))
                    .dutyDivNam(s(first(m, "DUTY_DIV_NAM", "dutyDivNam")))
                    .dutyEmcls(s(first(m, "DUTY_EMCLS", "dutyEmcls")))
                    .dutyEmclsName(s(first(m, "DUTY_EMCLS_NAME", "dutyEmclsName")))
                    .dutyEryn(s(first(m, "DUTY_ERYN", "dutyEryn")))

                    .dutyTime1s(s(first(m, "DUTY_TIME1S", "dutyTime1s")))
                    .dutyTime1c(s(first(m, "DUTY_TIME1C", "dutyTime1c")))
                    .dutyTime2s(s(first(m, "DUTY_TIME2S", "dutyTime2s")))
                    .dutyTime2c(s(first(m, "DUTY_TIME2C", "dutyTime2c")))
                    .dutyTime3s(s(first(m, "DUTY_TIME3S", "dutyTime3s")))
                    .dutyTime3c(s(first(m, "DUTY_TIME3C", "dutyTime3c")))
                    .dutyTime4s(s(first(m, "DUTY_TIME4S", "dutyTime4s")))
                    .dutyTime4c(s(first(m, "DUTY_TIME4C", "dutyTime4c")))
                    .dutyTime5s(s(first(m, "DUTY_TIME5S", "dutyTime5s")))
                    .dutyTime5c(s(first(m, "DUTY_TIME5C", "dutyTime5c")))
                    .dutyTime6s(s(first(m, "DUTY_TIME6S", "dutyTime6s")))
                    .dutyTime6c(s(first(m, "DUTY_TIME6C", "dutyTime6c")))
                    .dutyTime7s(s(first(m, "DUTY_TIME7S", "dutyTime7s")))
                    .dutyTime7c(s(first(m, "DUTY_TIME7C", "dutyTime7c")))

                    .wgs84Lat(d(first(m, "WGS84_LAT", "wgs84Lat")))
                    .wgs84Lon(d(first(m, "WGS84_LON", "wgs84Lon")))

                    .postCdn1(s(first(m, "POST_CDN1", "postCdn1")))
                    .postCdn2(s(first(m, "POST_CDN2", "postCdn2")))
                    .rnum(s(first(m, "RNUM", "rnum")))

                    .collectedOn(toLocalDate(first(m, "COLLECTED_ON", "collected_on", "collectedOn")))
                    .createdAt(toLocalDateTime(first(m, "CREATED_AT", "created_at", "createdAt")))
                    .updatedAt(toLocalDateTime(first(m, "UPDATED_AT", "updated_at", "updatedAt")))
                    .build();

            dtos.add(dto);
        }
        return dtos;
    }

    private List<AptTradesInfoDto> mapToAptTradesDtos(List<Map<String, Object>> items) {
        // items가 null이면 빈 리스트 반환 (안전 처리)
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }

        List<AptTradesInfoDto> dtos = new ArrayList<>(items.size());

        for (Map<String, Object> m : items) {
            // 1. 필수값 체크 (DataTypeUtil.s, first, isBlank 사용)
            String aptNm = s(first(m, "aptNm", "apt_nm"));
            if (isBlank(aptNm)) continue;

            // 2. 거래금액 콤마 제거 처리 (중요!)
            // API가 "82,500" 처럼 콤마를 줄 수 있는데, DataTypeUtil.l()은 이를 숫자로 인식 못함
            String dealAmountStr = s(first(m, "dealAmount", "deal_amount"));
            if (dealAmountStr != null) {
                dealAmountStr = dealAmountStr.replace(",", "");
            }

            // 3. 빌더 패턴으로 DTO 생성
            AptTradesInfoDto dto = AptTradesInfoDto.builder()
                    // --- 문자열 (String) ---
                    .sggCd(s(first(m, "sggCd", "sgg_cd")))
                    .umdCd(s(first(m, "umdCd", "umd_cd")))
                    .landCd(s(first(m, "landCd", "land_cd")))
                    .bonbun(s(first(m, "bonbun")))
                    .bubun(s(first(m, "bubun")))
                    .jibun(s(first(m, "jibun")))

                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .roadNm(s(first(m, "roadNm", "road_nm")))
                    .roadNmSggCd(s(first(m, "roadNmSggCd", "road_nm_sgg_cd")))
                    .roadNmCd(s(first(m, "roadNmCd", "road_nm_cd")))
                    .roadNmSeq(s(first(m, "roadNmSeq", "road_nm_seq")))
                    // DTO 필드명이 roadNmbCd 인지 roadNmNmbCd 인지 확인 필요 (여기서는 roadNmbCd로 가정)
                    .roadNmbCd(s(first(m, "roadNmbCd", "road_nmb_cd")))
                    .roadNmBonbun(s(first(m, "roadNmBonbun", "road_nm_bonbun")))
                    .roadNmBubun(s(first(m, "roadNmBubun", "road_nm_bubun")))

                    .aptNm(aptNm)
                    .aptDong(s(first(m, "aptDong", "apt_dong")))
                    .aptSeq(s(first(m, "aptSeq", "apt_seq")))

                    .dealingGbn(s(first(m, "dealingGbn", "dealing_gbn")))
                    .cdealType(s(first(m, "cdealType", "cdeal_type")))
                    .cdealDay(s(first(m, "cdealDay", "cdeal_day")))
                    .estateAgentSggNm(s(first(m, "estateAgentSggNm", "estate_agent_sgg_nm")))
                    .slerGbn(s(first(m, "slerGbn", "sler_gbn")))
                    .buyerGbn(s(first(m, "buyerGbn", "buyer_gbn")))
                    .rgstDate(s(first(m, "rgstDate", "rgst_date")))
                    .landLeaseholdGbn(s(first(m, "landLeaseholdGbn", "land_leasehold_gbn")))

                    // --- 정수형 (Integer) ---
                    // DataTypeUtil.i() 사용
                    .buildYear(i(first(m, "buildYear", "build_year")))
                    .floor(i(first(m, "floor")))
                    .dealYear(i(first(m, "dealYear", "deal_year")))
                    .dealMonth(i(first(m, "dealMonth", "deal_month")))
                    .dealDay(i(first(m, "dealDay", "deal_day")))

                    // --- 금액 (Long) ---
                    // 위에서 콤마 제거한 dealAmountStr 사용 + DataTypeUtil.l() 사용
                    .dealAmount(l(dealAmountStr))

                    // --- 면적 (BigDecimal) ---
                    // ★ bd 대신 DataTypeUtil.decimal() 사용
                    .excluUseAr(decimal(first(m, "excluUseAr", "exclu_use_ar")))

                    // --- 날짜/시간 ---
                    .createdAt(String.valueOf(LocalDateTime.now())) // 수집 시간
                    .build();

            dtos.add(dto);
        }
        return dtos;
    }
    /**
     * Map 리스트를 AptRentsInfoDto 리스트로 변환
     */
    private List<AptRentsInfoDto> mapToAptRentsDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        return list.stream().map(m -> {
            AptRentsInfoDto dto = new AptRentsInfoDto();

            // 기본 정보
            dto.setSggCd(String.valueOf(m.get("sggCd")));
            dto.setUmdNm(String.valueOf(m.get("umdNm")));
            dto.setJibun(String.valueOf(m.get("jibun")));
            dto.setAptNm(String.valueOf(m.get("aptNm")));
            dto.setAptSeq(String.valueOf(m.get("aptSeq")));

            // 숫자형 (공백/Null 처리 포함)
            dto.setBuildYear(toInt(m.get("buildYear")));
            dto.setFloor(toInt(m.get("floor")));
            dto.setExcluUseAr(toDouble(m.get("excluUseAr")));

            // 날짜
            dto.setDealYear(toInt(m.get("dealYear")));
            dto.setDealMonth(toInt(m.get("dealMonth")));
            dto.setDealDay(DataTypeUtil.toInt(m.get("dealDay")));

            // 금액 (콤마 제거 필수)
            dto.setDeposit(toLong(m.get("deposit")));
            dto.setMonthlyRent(toLong(m.get("monthlyRent")));

            // 계약 상세
            dto.setContractTerm(String.valueOf(m.get("contractTerm")));
            dto.setContractType(String.valueOf(m.get("contractType")));
            dto.setUseRRRight(String.valueOf(m.get("useRRRight")));
            dto.setPreDeposit(toLong(m.get("preDeposit")));
            dto.setPreMonthlyRent(toLong(m.get("preMonthlyRent")));

            // 도로명 주소
            dto.setRoadNm(String.valueOf(m.get("roadnm")));
            dto.setRoadNmSggCd(String.valueOf(m.get("roadnmsggcd")));
            dto.setRoadNmCd(String.valueOf(m.get("roadnmcd")));
            dto.setRoadNmSeq(String.valueOf(m.get("roadnmseq")));
            dto.setRoadNmbCd(String.valueOf(m.get("roadnmbcd")));
            dto.setRoadNmBonbun(String.valueOf(m.get("roadnmbonbun")));
            dto.setRoadNmBubun(String.valueOf(m.get("roadnmbubun")));

            return dto;
        }).collect(Collectors.toList());
    }

    private List<OffiTradesInfoDto> mapToOffiTradesDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        List<OffiTradesInfoDto> dtos = new ArrayList<>(list.size());
        for (Map<String, Object> m : list) {
            String offiNm = s(first(m, "offiNm", "offi_nm"));
            if (isBlank(offiNm)) continue;

            OffiTradesInfoDto dto = OffiTradesInfoDto.builder()
                    .sggCd(s(first(m, "sggCd", "sgg_cd")))
                    .sggNm(s(first(m, "sggNm", "sgg_nm")))
                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .jibun(s(first(m, "jibun")))
                    .offiNm(offiNm)
                    .buildYear(toInt(first(m, "buildYear", "build_year")))
                    .excluUseAr(decimal(first(m, "excluUseAr", "exclu_use_ar")))
                    .floor(toInt(first(m, "floor")))
                    .dealYear(toInt(first(m, "dealYear", "deal_year")))
                    .dealMonth(toInt(first(m, "dealMonth", "deal_month")))
                    .dealDay(toInt(first(m, "dealDay", "deal_day")))
                    // 천 단위 쉼표("20,794")가 포함되므로 반드시 toLong 사용
                    .dealAmount(toLong(first(m, "dealAmount", "deal_amount")))
                    .dealingGbn(s(first(m, "dealingGbn", "dealing_gbn")))
                    .cdealType(s(first(m, "cdealType", "cdeal_type")))
                    .cdealDay(s(first(m, "cdealDay", "cdeal_day")))
                    .estateAgentSggNm(s(first(m, "estateAgentSggNm", "estate_agent_sgg_nm")))
                    .slerGbn(s(first(m, "slerGbn", "sler_gbn")))
                    .buyerGbn(s(first(m, "buyerGbn", "buyer_gbn")))
                    .createdAt(String.valueOf(LocalDateTime.now()))
                    .build();
            dtos.add(dto);
        }
        return dtos;
    }

    private List<OffiRentsInfoDto> mapToOffiRentsDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        List<OffiRentsInfoDto> dtos = new ArrayList<>(list.size());
        for (Map<String, Object> m : list) {
            String offiNm = s(first(m, "offiNm", "offi_nm"));
            if (isBlank(offiNm)) continue;

            OffiRentsInfoDto dto = OffiRentsInfoDto.builder()
                    .sggCd(s(first(m, "sggCd", "sgg_cd")))
                    .sggNm(s(first(m, "sggNm", "sgg_nm")))
                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .jibun(s(first(m, "jibun")))
                    .offiNm(offiNm)
                    .buildYear(toInt(first(m, "buildYear", "build_year")))
                    .excluUseAr(decimal(first(m, "excluUseAr", "exclu_use_ar")))
                    .floor(toInt(first(m, "floor")))
                    .dealYear(toInt(first(m, "dealYear", "deal_year")))
                    .dealMonth(toInt(first(m, "dealMonth", "deal_month")))
                    .dealDay(toInt(first(m, "dealDay", "deal_day")))
                    // 천 단위 쉼표("19,250")가 포함되므로 반드시 toLong 사용
                    .deposit(toLong(first(m, "deposit")))
                    .monthlyRent(toLong(first(m, "monthlyRent", "monthly_rent")))
                    .contractTerm(s(first(m, "contractTerm", "contract_term")))
                    .contractType(s(first(m, "contractType", "contract_type")))
                    .useRRRight(s(first(m, "useRRRight", "use_rr_right")))
                    .preDeposit(toLong(first(m, "preDeposit", "pre_deposit")))
                    .preMonthlyRent(toLong(first(m, "preMonthlyRent", "pre_monthly_rent")))
                    .createdAt(String.valueOf(LocalDateTime.now()))
                    .build();
            dtos.add(dto);
        }
        return dtos;
    }

    private static final java.math.BigDecimal MAX_AREA_10_4 = new java.math.BigDecimal("999999.9999");
    private static final java.math.BigDecimal MAX_AREA_12_4 = new java.math.BigDecimal("99999999.9999");

    private static java.math.BigDecimal safeArea(java.math.BigDecimal v, java.math.BigDecimal maxAbs) {
        if (v == null) return null;
        return v.abs().compareTo(maxAbs) > 0 ? null : v;
    }

    private List<RhTradesInfoDto> mapToRhTradesDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        List<RhTradesInfoDto> dtos = new ArrayList<>(list.size());
        for (Map<String, Object> m : list) {
            String sggCd = s(first(m, "sggCd", "sgg_cd"));
            Integer dealYear = toInt(first(m, "dealYear", "deal_year"));
            if (isBlank(sggCd) || dealYear == null) continue;

            RhTradesInfoDto dto = RhTradesInfoDto.builder()
                    .sggCd(sggCd)
                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .jibun(s(first(m, "jibun")))
                    .mhouseNm(s(first(m, "mhouseNm", "mhouse_nm")))
                    .houseType(s(first(m, "houseType", "house_type")))
                    .buildYear(toInt(first(m, "buildYear", "build_year")))
                    .excluUseAr(safeArea(decimal(first(m, "excluUseAr", "exclu_use_ar")), MAX_AREA_10_4))
                    .landAr(safeArea(decimal(first(m, "landAr", "land_ar")), MAX_AREA_12_4))
                    .floor(toInt(first(m, "floor")))
                    .dealYear(dealYear)
                    .dealMonth(toInt(first(m, "dealMonth", "deal_month")))
                    .dealDay(toInt(first(m, "dealDay", "deal_day")))
                    .dealAmount(toLong(first(m, "dealAmount", "deal_amount")))
                    .dealingGbn(s(first(m, "dealingGbn", "dealing_gbn")))
                    .cdealType(s(first(m, "cdealType", "cdeal_type")))
                    .cdealDay(s(first(m, "cdealDay", "cdeal_day")))
                    .rgstDate(s(first(m, "rgstDate", "rgst_date")))
                    .estateAgentSggNm(s(first(m, "estateAgentSggNm", "estate_agent_sgg_nm")))
                    .slerGbn(s(first(m, "slerGbn", "sler_gbn")))
                    .buyerGbn(s(first(m, "buyerGbn", "buyer_gbn")))
                    .createdAt(String.valueOf(LocalDateTime.now()))
                    .build();
            dtos.add(dto);
        }
        return dtos;
    }

    private List<RhRentsInfoDto> mapToRhRentsDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        List<RhRentsInfoDto> dtos = new ArrayList<>(list.size());
        for (Map<String, Object> m : list) {
            String sggCd = s(first(m, "sggCd", "sgg_cd"));
            Integer dealYear = toInt(first(m, "dealYear", "deal_year"));
            if (isBlank(sggCd) || dealYear == null) continue;

            RhRentsInfoDto dto = RhRentsInfoDto.builder()
                    .sggCd(sggCd)
                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .jibun(s(first(m, "jibun")))
                    .mhouseNm(s(first(m, "mhouseNm", "mhouse_nm")))
                    .houseType(s(first(m, "houseType", "house_type")))
                    .buildYear(toInt(first(m, "buildYear", "build_year")))
                    .excluUseAr(safeArea(decimal(first(m, "excluUseAr", "exclu_use_ar")), MAX_AREA_10_4))
                    .floor(toInt(first(m, "floor")))
                    .dealYear(dealYear)
                    .dealMonth(toInt(first(m, "dealMonth", "deal_month")))
                    .dealDay(toInt(first(m, "dealDay", "deal_day")))
                    .deposit(toLong(first(m, "deposit")))
                    .monthlyRent(toLong(first(m, "monthlyRent", "monthly_rent")))
                    .contractTerm(s(first(m, "contractTerm", "contract_term")))
                    .contractType(s(first(m, "contractType", "contract_type")))
                    .useRRRight(s(first(m, "useRRRight", "use_rr_right")))
                    .preDeposit(toLong(first(m, "preDeposit", "pre_deposit")))
                    .preMonthlyRent(toLong(first(m, "preMonthlyRent", "pre_monthly_rent")))
                    .createdAt(String.valueOf(LocalDateTime.now()))
                    .build();
            dtos.add(dto);
        }
        return dtos;
    }

    private List<ShTradesInfoDto> mapToShTradesDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        List<ShTradesInfoDto> dtos = new ArrayList<>(list.size());
        for (Map<String, Object> m : list) {
            String sggCd = s(first(m, "sggCd", "sgg_cd"));
            Integer dealYear = toInt(first(m, "dealYear", "deal_year"));
            if (isBlank(sggCd) || dealYear == null) continue;

            ShTradesInfoDto dto = ShTradesInfoDto.builder()
                    .sggCd(sggCd)
                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .jibun(s(first(m, "jibun")))
                    .houseType(s(first(m, "houseType", "house_type")))
                    .buildYear(toInt(first(m, "buildYear", "build_year")))
                    .totalFloorAr(safeArea(decimal(first(m, "totalFloorAr", "total_floor_ar")), MAX_AREA_12_4))
                    .plottageAr(safeArea(decimal(first(m, "plottageAr", "plottage_ar")), MAX_AREA_12_4))
                    .dealYear(dealYear)
                    .dealMonth(toInt(first(m, "dealMonth", "deal_month")))
                    .dealDay(toInt(first(m, "dealDay", "deal_day")))
                    .dealAmount(toLong(first(m, "dealAmount", "deal_amount")))
                    .dealingGbn(s(first(m, "dealingGbn", "dealing_gbn")))
                    .cdealType(s(first(m, "cdealType", "cdeal_type")))
                    .cdealDay(s(first(m, "cdealDay", "cdeal_day")))
                    .estateAgentSggNm(s(first(m, "estateAgentSggNm", "estate_agent_sgg_nm")))
                    .slerGbn(s(first(m, "slerGbn", "sler_gbn")))
                    .buyerGbn(s(first(m, "buyerGbn", "buyer_gbn")))
                    .createdAt(String.valueOf(LocalDateTime.now()))
                    .build();
            dtos.add(dto);
        }
        return dtos;
    }

    private List<ShRentsInfoDto> mapToShRentsDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        List<ShRentsInfoDto> dtos = new ArrayList<>(list.size());
        for (Map<String, Object> m : list) {
            String sggCd = s(first(m, "sggCd", "sgg_cd"));
            Integer dealYear = toInt(first(m, "dealYear", "deal_year"));
            if (isBlank(sggCd) || dealYear == null) continue;

            ShRentsInfoDto dto = ShRentsInfoDto.builder()
                    .sggCd(sggCd)
                    .umdNm(s(first(m, "umdNm", "umd_nm")))
                    .houseType(s(first(m, "houseType", "house_type")))
                    .buildYear(toInt(first(m, "buildYear", "build_year")))
                    .totalFloorAr(safeArea(decimal(first(m, "totalFloorAr", "total_floor_ar")), MAX_AREA_12_4))
                    .dealYear(dealYear)
                    .dealMonth(toInt(first(m, "dealMonth", "deal_month")))
                    .dealDay(toInt(first(m, "dealDay", "deal_day")))
                    .deposit(toLong(first(m, "deposit")))
                    .monthlyRent(toLong(first(m, "monthlyRent", "monthly_rent")))
                    .contractTerm(s(first(m, "contractTerm", "contract_term")))
                    .contractType(s(first(m, "contractType", "contract_type")))
                    .useRRRight(s(first(m, "useRRRight", "use_rr_right")))
                    .preDeposit(toLong(first(m, "preDeposit", "pre_deposit")))
                    .preMonthlyRent(toLong(first(m, "preMonthlyRent", "pre_monthly_rent")))
                    .createdAt(String.valueOf(LocalDateTime.now()))
                    .build();
            dtos.add(dto);
        }
        return dtos;
    }
    /**
     * Map<String, Object> 리스트를 FcltInfoDto 리스트로 변환
     */
    /**
     * 학교(초·중·고) 적재.
     *
     * <p>공공시설(`insertFcltInfo`)과 같은 틀이지만 <b>뷰를 만들지 않는다</b> — 부동산 지도가
     * 표를 직접 읽는다(WFS 레이어가 아니다). 지도 서비스에서도 쓰게 되면 그때 뷰를 더한다.
     *
     * <p><b>돌려주는 값은 "오늘 새로 생긴 학교 수"</b> 다(적재한 전체 건수가 아니다). 날마다
     * 같은 1만 2천 건을 받아 덮어쓰므로 전체 건수는 매일 같아 아무것도 알려 주지 않는다.
     */
    @Override
    public int insertSchoolInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<SchoolInfoDto> rows = mapToSchoolInfoDtos(item);
        // 원천 응답 안에 같은 학교ID 가 섞여 오는 경우가 있다(표준데이터에서 실제로 겪은 일)
        rows = DataTypeUtil.dedupeBy(rows, SchoolInfoDto::getSchoolId);

        if (rows.isEmpty()) {
            log.info("저장할 학교 데이터가 없습니다.");
            return 0;
        }

        log.info(">> 학교 저장 시작: 총 " + rows.size() + "건 (중복 제거 후)");

        final int batchSize = 500;
        int added = 0;      // 오늘 새로 생긴 학교
        int updated = 0;    // 원래 있던 학교(주소·좌표만 갱신)
        for (int i = 0; i < rows.size(); i += batchSize) {
            List<SchoolInfoDto> chunk = rows.subList(i, Math.min(i + batchSize, rows.size()));
            for (String mark : mapper.insertSchoolInfo(chunk)) {
                if ("new".equals(mark)) added++; else updated++;
            }
        }
        // 날마다 받으므로 **늘어난 수**가 보여야 한다 — 전체 건수만 찍으면 매일 같은 숫자다
        log.info("학교 적재 완료: 새로 들어온 곳 {}곳 · 이미 있던 곳 {}곳", added, updated);
        return added;
    }

    /**
     * 응답 한 건 → DTO.
     *
     * <p><b>항목 이름을 하나로 못 박지 않는다.</b> 표준데이터는 제공 형식(JSON/XML)과 개편에 따라
     * 같은 뜻의 항목 이름이 달라진다 — `first()` 로 후보를 여러 개 받아 먼저 잡히는 값을 쓴다
     * (이 저장소의 기존 규칙). 못 읽은 항목이 있어도 `rawJson` 에 원본이 남아 되살릴 수 있다.
     */
    private List<SchoolInfoDto> mapToSchoolInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        ObjectMapper json = new ObjectMapper();

        return list.stream().map(m -> {
            SchoolInfoDto dto = new SchoolInfoDto();

            // 앞의 것이 **포털 명세에 적힌 진짜 이름**이다(2026-12-09 요청주소 화면에서 확인).
            // 뒤의 것들은 개편 대비다 — 이름이 바뀌어도 값이 조용히 비지 않게.
            dto.setSchoolId(toStr(first(m, "schoolId", "SCHOOL_ID")));
            dto.setSchoolNm(toStr(first(m, "schoolNm", "SCHOOL_NM")));
            dto.setSchoolLevel(toStr(first(m, "schoolSe", "schoolLevel", "SCHOOL_SE")));         // 학교급구분
            dto.setEstablishType(toStr(first(m, "fondType", "establishType", "FOND_TYPE")));     // 설립형태
            dto.setMainBranch(toStr(first(m, "bnhhSe", "mainBranchSe", "BNHH_SE")));             // 본교분교구분
            dto.setOperationState(toStr(first(m, "operSttus", "operationState", "OPER_STTUS"))); // 운영상태

            dto.setLnmadr(toStr(first(m, "lnmadr", "LNMADR")));                                   // 소재지지번주소
            dto.setRdnmadr(toStr(first(m, "rdnmadr", "RDNMADR")));                                // 소재지도로명주소
            dto.setEdofcNm(toStr(first(m, "cddcNm", "edofcNm", "CDDC_NM")));                      // 시도교육청명
            dto.setSprtEdofcNm(toStr(first(m, "edcSportNm", "sprtEdofcNm", "EDC_SPORT_NM")));     // 교육지원청명

            dto.setEstablishDate(dateText(first(m, "fondDate", "establishDate", "FOND_DATE")));   // 설립일자
            dto.setReferenceDate(dateText(first(m, "referenceDate", "REFERENCE_DATE")));          // 데이터기준일자

            dto.setLat(toDouble(first(m, "latitude", "LATITUDE")));
            dto.setLon(toDouble(first(m, "longitude", "LONGITUDE")));

            try {
                dto.setRawJson(json.writeValueAsString(m));
            } catch (Exception e) {
                dto.setRawJson(null);   // 원본 보관은 덤이다 — 실패해도 적재를 막지 않는다
            }
            return dto;
        })
        // 학교ID 나 좌표가 없는 행은 버린다(지도에 찍을 수 없고 기본키도 없다)
        .filter(d -> d.getSchoolId() != null && !d.getSchoolId().isBlank())
        .collect(Collectors.toList());
    }

    /** 날짜처럼 생긴 값을 `yyyy-MM-dd` 로. 못 읽으면 null(원본은 rawJson 에 남는다). */
    private String dateText(Object value) {
        LocalDate date = DataTypeUtil.toLocalDate(value);
        return date == null ? null : date.toString();
    }

    /**
     * 도시공원 적재.
     *
     * <p>학교(`insertSchoolInfo`)와 같은 틀이다 — <b>뷰를 만들지 않고</b>(부동산 지도가 표를
     * 직접 읽는다) 돌려주는 값은 <b>"오늘 새로 생긴 공원 수"</b> 다.
     */
    @Override
    public int insertParkInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<ParkInfoDto> rows = mapToParkInfoDtos(item);
        // 지자체 자료를 병합한 것이라 같은 관리번호가 섞여 오는 경우가 있다
        rows = DataTypeUtil.dedupeBy(rows, ParkInfoDto::getParkId);

        if (rows.isEmpty()) {
            log.info("저장할 공원 데이터가 없습니다.");
            return 0;
        }

        log.info(">> 공원 저장 시작: 총 " + rows.size() + "건 (중복 제거 후)");

        /*
          **500 이 아니라 300 이다.** 보유시설 글이 길어(한 건에 수백 자) 바인드 파라미터가
          학교보다 무겁다 — 한 묶음을 키우면 PostgreSQL 쪽 한도에 먼저 닿는다.
        */
        final int batchSize = 300;
        int added = 0;      // 오늘 새로 생긴 공원
        int updated = 0;    // 원래 있던 공원(면적·주소·시설만 갱신)
        for (int i = 0; i < rows.size(); i += batchSize) {
            List<ParkInfoDto> chunk = rows.subList(i, Math.min(i + batchSize, rows.size()));
            for (String mark : mapper.insertParkInfo(chunk)) {
                if ("new".equals(mark)) added++; else updated++;
            }
        }
        log.info("공원 적재 완료: 새로 들어온 곳 {}곳 · 이미 있던 곳 {}곳", added, updated);
        return added;
    }

    /**
     * 응답 한 건 → DTO.
     *
     * <p><b>명세와 실제 응답의 이름이 다르다</b>(2026-12-10 첫 호출에서 확인). 포털 명세의
     * "출력결과" 표에는 `PARK_NM` 처럼 <b>대문자 스네이크</b>로 적혀 있는데 <b>실제 JSON 은
     * 카멜</b>이다(`parkNm` · `latitude` · `insttNm`). 명세만 믿고 한 이름으로 못 박았으면
     * <b>모든 칸이 조용히 비어</b> 들어왔을 것이다 — `first()` 에 두 꼴을 함께 넣어 둔 것이
     * 그대로 살렸다. 새 표준데이터를 붙일 때도 <b>한 이름만 적지 말 것.</b>
     */
    private List<ParkInfoDto> mapToParkInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        ObjectMapper json = new ObjectMapper();

        return list.stream().map(m -> {
            ParkInfoDto dto = new ParkInfoDto();

            dto.setParkNm(toStr(first(m, "PARK_NM", "parkNm")));
            dto.setParkSe(toStr(first(m, "PARK_SE", "parkSe")));
            dto.setRdnmadr(toStr(first(m, "RDNMADR", "rdnmadr")));
            dto.setLnmadr(toStr(first(m, "LNMADR", "lnmadr")));
            dto.setParkAr(toDouble(first(m, "PARK_AR", "parkAr")));

            dto.setMvmFclty(toStr(first(m, "MVM_FCLTY", "mvmFclty")));            // 운동시설
            dto.setAmsmtFclty(toStr(first(m, "AMSMT_FCLTY", "amsmtFclty")));      // 유희시설(놀이터)
            dto.setCnvnncFclty(toStr(first(m, "CNVNNC_FCLTY", "cnvnncFclty")));   // 편익시설
            dto.setCltrFclty(toStr(first(m, "CLTR_FCLTY", "cltrFclty")));         // 교양시설
            dto.setEtcFclty(toStr(first(m, "ETC_FCLTY", "etcFclty")));            // 기타시설

            dto.setAppnNtfcDate(dateText(first(m, "APPN_NTFC_DATE", "appnNtfcDate")));
            dto.setInstitutionNm(toStr(first(m, "INSTITUTION_NM", "institutionNm")));
            dto.setPhoneNumber(toStr(first(m, "PHONE_NUMBER", "phoneNumber")));
            dto.setInsttNm(toStr(first(m, "instt_nm", "INSTT_NM", "insttNm")));
            dto.setReferenceDate(dateText(first(m, "REFERENCE_DATE", "referenceDate")));

            dto.setLat(toDouble(first(m, "LATITUDE", "latitude")));
            dto.setLon(toDouble(first(m, "LONGITUDE", "longitude")));

            dto.setParkId(parkKeyOf(toStr(first(m, "MANAGE_NO", "manageNo")), dto));

            try {
                dto.setRawJson(json.writeValueAsString(m));
            } catch (Exception e) {
                dto.setRawJson(null);   // 원본 보관은 덤이다 — 실패해도 적재를 막지 않는다
            }
            return dto;
        })
        // 이름이나 좌표가 없는 행은 버린다(지도에 찍을 수 없다)
        .filter(d -> d.getParkNm() != null && !d.getParkNm().isBlank()
                && d.getLat() != null && d.getLon() != null)
        .collect(Collectors.toList());
    }

    /**
     * 공원 기본키 — <b>관리번호 + 좌표</b>(`41220-00093@36.9926,127.0724`).
     *
     * <p><b>관리번호만으로는 안 된다</b>(2026-12-10 첫 수집에서 드러났다). 전국 18,558건 중
     * 관리번호가 겹치는 행이 <b>1,531건</b>이고, 그중 <b>751건은 서로 다른 공원</b>이다
     * (예: `29200-00038` 이 광주 신안어린이공원과 광산구 우리뜰에 함께 붙어 있다). 번호만
     * 열쇠로 쓰면 그 751곳이 <b>조용히 지도에서 사라진다.</b>
     *
     * <p><b>이름은 넣지 않는다.</b> 같은 공원이 기관을 옮겨 다시 등록되면서 이름만 다르게
     * 적히는 경우가 150건 있다("무지개" vs "무지개공원", 광주광역시 vs 전남광주통합특별시).
     * 이름을 넣으면 <b>같은 자리에 점이 둘</b> 생긴다 — 넣지 않으면 한 행으로 합쳐진다.
     *
     * <p><b>좌표는 소수 넷째 자리(약 11m)로 반올림</b>해 붙인다. 원천이 좌표를 미세하게
     * 보정해도 같은 행으로 남게 하기 위해서다. 그보다 크게 옮기면 새 행이 생기므로,
     * 오래 갱신되지 않은 행 정리는 `collected_on` 으로 한다(`db/map/map_park.sql` 참고).
     *
     * <p>관리번호가 비어 오면(지금 자료에는 없다) 제공기관·이름·좌표로 <b>대신 만든다</b> —
     * 버리면 그만큼 공원이 지도에서 빠진다. 그 키는 `X-` 로 시작해 원천 번호와 구분된다.
     */
    private static String parkKeyOf(String manageNo, ParkInfoDto dto) {
        String spot = coordKey(dto.getLat()) + "," + coordKey(dto.getLon());
        if (manageNo != null && !manageNo.isBlank()) {
            return manageNo.trim() + "@" + spot;
        }
        String seed = (dto.getInsttNm() == null ? "" : dto.getInsttNm()) + "|"
                + (dto.getParkNm() == null ? "" : dto.getParkNm()) + "|" + spot;
        return "X-" + Integer.toHexString(seed.hashCode());
    }

    /** 좌표를 소수 넷째 자리(약 11m)로 고정한 글자. 자리 수를 늘리면 미세 보정마다 새 행이 생긴다. */
    private static String coordKey(Double value) {
        return value == null ? "x" : String.format(java.util.Locale.ROOT, "%.4f", value);
    }

    /**
     * 어린이집 적재 — `map.daycare`.
     *
     * <p><b>항목의 영문 이름을 포털이 공개하지 않는다</b>(2026-12-10 확인: 한글 이름만 적혀
     * 있고 활용신청 전에는 한 건도 못 불러 본다). 그래서 후보 이름을 넉넉히 늘어놓고,
     * <b>한 건도 못 읽으면 실제 항목 이름을 로그에 찍는다</b> — 공원에서 겪은 "값만 조용히
     * 비는" 일을 되풀이하지 않기 위한 장치다.
     */
    @Override
    @Transactional
    public int insertDaycareInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<DaycareInfoDto> rows = mapToDaycareInfoDtos(item);
        warnIfNothingMapped("어린이집", item, rows.size());
        rows = DataTypeUtil.dedupeBy(rows, DaycareInfoDto::getDaycareId);
        if (rows.isEmpty()) return 0;

        log.info(">> 어린이집 저장 시작: 총 " + rows.size() + "건 (중복 제거 후)");

        final int batchSize = 500;
        int added = 0, updated = 0;
        for (int i = 0; i < rows.size(); i += batchSize) {
            List<DaycareInfoDto> chunk = rows.subList(i, Math.min(i + batchSize, rows.size()));
            for (String mark : mapper.insertDaycareInfo(chunk)) {
                if ("new".equals(mark)) added++; else updated++;
            }
        }
        log.info("어린이집 적재 완료: 새로 들어온 곳 {}곳 · 이미 있던 곳 {}곳", added, updated);
        return added;
    }

    /** 도서관 적재 — `map.library`. */
    @Override
    @Transactional
    public int insertLibraryInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<LibraryInfoDto> rows = mapToLibraryInfoDtos(item);
        warnIfNothingMapped("도서관", item, rows.size());
        rows = DataTypeUtil.dedupeBy(rows, LibraryInfoDto::getLibraryId);
        if (rows.isEmpty()) return 0;

        log.info(">> 도서관 저장 시작: 총 " + rows.size() + "건 (중복 제거 후)");

        final int batchSize = 500;
        int added = 0, updated = 0;
        for (int i = 0; i < rows.size(); i += batchSize) {
            List<LibraryInfoDto> chunk = rows.subList(i, Math.min(i + batchSize, rows.size()));
            for (String mark : mapper.insertLibraryInfo(chunk)) {
                if ("new".equals(mark)) added++; else updated++;
            }
        }
        log.info("도서관 적재 완료: 새로 들어온 곳 {}곳 · 이미 있던 곳 {}곳", added, updated);
        return added;
    }

    /** 전통시장 적재 — `map.market`. */
    @Override
    @Transactional
    public int insertMarketInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<MarketInfoDto> rows = mapToMarketInfoDtos(item);
        warnIfNothingMapped("전통시장", item, rows.size());
        rows = DataTypeUtil.dedupeBy(rows, MarketInfoDto::getMarketId);
        if (rows.isEmpty()) return 0;

        log.info(">> 전통시장 저장 시작: 총 " + rows.size() + "건 (중복 제거 후)");

        final int batchSize = 300;      // 취급 품목 글이 길어 공원과 같은 크기로 둔다
        int added = 0, updated = 0;
        for (int i = 0; i < rows.size(); i += batchSize) {
            List<MarketInfoDto> chunk = rows.subList(i, Math.min(i + batchSize, rows.size()));
            for (String mark : mapper.insertMarketInfo(chunk)) {
                if ("new".equals(mark)) added++; else updated++;
            }
        }
        log.info("전통시장 적재 완료: 새로 들어온 곳 {}곳 · 이미 있던 곳 {}곳", added, updated);
        return added;
    }

    /**
     * 전국 대규모·준대규모점포(대형마트·백화점·복합쇼핑몰·SSM) 적재.
     *
     * <p>원천 좌표(EPSG:5174)가 비어 있는 행은 Kakao 주소/키워드 지오코딩으로 WGS84 좌표를 보완한다.
     */
    @Override
    @Transactional
    public int insertMartInfo(List<Map<String, Object>> item) throws Exception {
        if (item == null || item.isEmpty()) return 0;

        List<MartInfoDto> rows = mapToMartInfoDtos(item);
        warnIfNothingMapped("대규모점포", item, rows.size());
        rows = DataTypeUtil.dedupeBy(rows, MartInfoDto::getMngNo);
        if (rows.isEmpty()) return 0;

        int geoOk = fillMissingMartCoordsByKakao(rows);
        log.info(">> 대규모점포 저장 시작: 총 {}건 (중복 제거 후, Kakao 좌표 보완 {}건)", rows.size(), geoOk);

        final int batchSize = 300;
        int added = 0, updated = 0;
        for (int i = 0; i < rows.size(); i += batchSize) {
            List<MartInfoDto> chunk = rows.subList(i, Math.min(i + batchSize, rows.size()));
            for (String mark : mapper.insertMartInfo(chunk)) {
                if ("new".equals(mark)) added++; else updated++;
            }
        }
        log.info("대규모점포 적재 완료: 새로 들어온 곳 {}곳 · 이미 있던 곳 {}곳", added, updated);
        return added;
    }

    /** 원천 응답 → 대규모점포 DTO. */
    private List<MartInfoDto> mapToMartInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        return list.stream().map(m -> {
            MartInfoDto dto = new MartInfoDto();
            dto.setMngNo(toStr(first(m, "MNG_NO", "mngNo")));
            dto.setBplcNm(toStr(first(m, "BPLC_NM", "bplcNm")));
            dto.setStorSeNm(toStr(first(m, "STOR_SE_NM", "storSeNm")));
            dto.setBzstatSeNm(toStr(first(m, "BZSTAT_SE_NM", "bzstatSeNm")));
            dto.setSalsSttsCd(toStr(first(m, "SALS_STTS_CD", "salsSttsCd")));
            dto.setSalsSttsNm(toStr(first(m, "SALS_STTS_NM", "salsSttsNm")));
            dto.setDtlSalsSttsNm(toStr(first(m, "DTL_SALS_STTS_NM", "dtlSalsSttsNm")));

            dto.setLctnArea(toDouble(first(m, "LCTN_AREA", "lctnArea")));
            dto.setRdnmadr(toStr(first(m, "ROAD_NM_ADDR", "roadNmAddr")));
            dto.setLnmadr(toStr(first(m, "LOTNO_ADDR", "lotnoAddr")));
            dto.setPhoneNumber(toStr(first(m, "TELNO", "telno")));
            dto.setLcpmtYmd(toStr(first(m, "LCPMT_YMD", "lcpmtYmd")));

            dto.setTmX(toDouble(first(m, "CRD_INFO_X", "crdInfoX")));
            dto.setTmY(toDouble(first(m, "CRD_INFO_Y", "crdInfoY")));

            String upd = toStr(first(m, "LAST_MDFCN_PNT", "DAT_UPDT_PNT", "lastMdfcnPnt", "datUpdtPnt"));
            if (upd != null && upd.length() >= 10) {
                dto.setReferenceDate(dateText(upd.substring(0, 10)));
            }

            try {
                dto.setRawJson(objectMapper.writeValueAsString(m));
            } catch (Exception e) {
                dto.setRawJson(null);
            }
            return dto;
        })
        .filter(d -> d.getMngNo() != null && !d.getMngNo().isBlank()
                && d.getBplcNm() != null && !d.getBplcNm().isBlank())
        .collect(Collectors.toList());
    }

    /** 원천 TM 좌표가 비어 있는 대규모점포를 Kakao 주소/키워드 API로 보완한다(연속 5회 오류 시 차단). */
    private int fillMissingMartCoordsByKakao(List<MartInfoDto> rows) {
        if (kakaoApiKey == null || kakaoApiKey.isBlank()) return 0;
        int ok = 0;
        int consecErrors = 0;
        for (MartInfoDto d : rows) {
            boolean hasTm = d.getTmX() != null && d.getTmY() != null
                    && d.getTmX() >= 50000 && d.getTmX() <= 700000
                    && d.getTmY() >= 50000 && d.getTmY() <= 700000;
            if (hasTm || (d.getLon() != null && d.getLat() != null)) continue;

            try {
                double[] xy = resolveMartCoordByKakao(d);
                consecErrors = 0;
                if (xy != null) {
                    d.setLon(xy[0]);
                    d.setLat(xy[1]);
                    ok++;
                }
                Thread.sleep(30L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (++consecErrors >= 5) {
                    log.warn("대규모점포 Kakao 좌표 보완 연속 오류(5회)로 중단: {}", e.getClass().getSimpleName());
                    break;
                }
            }
        }
        return ok;
    }

    private double[] resolveMartCoordByKakao(MartInfoDto d) throws Exception {
        // 1) 도로명주소 (원문 → 상세호수·괄호 제거본)
        if (d.getRdnmadr() != null && !d.getRdnmadr().isBlank()) {
            String road = d.getRdnmadr().trim();
            double[] xy = kakaoSearchCoord("address", road);
            if (xy != null) return xy;
            String clean = road.replaceAll("\\([^)]*\\)", "").replaceAll(",.*$", "").trim();
            if (!clean.isBlank() && !clean.equals(road)) {
                xy = kakaoSearchCoord("address", clean);
                if (xy != null) return xy;
            }
        }
        // 2) 지번주소
        if (d.getLnmadr() != null && !d.getLnmadr().isBlank()) {
            double[] xy = kakaoSearchCoord("address", d.getLnmadr().trim());
            if (xy != null) return xy;
        }
        // 3) 사업장명 키워드 (주소 앞 2어절 + 사업장명)
        String regionPrefix = "";
        String addr = (d.getRdnmadr() != null && !d.getRdnmadr().isBlank()) ? d.getRdnmadr() : d.getLnmadr();
        if (addr != null && !addr.isBlank()) {
            String[] parts = addr.trim().split("\\s+");
            if (parts.length >= 2) regionPrefix = parts[0] + " " + parts[1] + " ";
            else if (parts.length == 1) regionPrefix = parts[0] + " ";
        }
        return kakaoSearchCoord("keyword", (regionPrefix + d.getBplcNm()).trim());
    }

    private double[] kakaoSearchCoord(String mode, String query) throws Exception {
        if (query == null || query.isBlank()) return null;
        String endpoint = "keyword".equals(mode)
                ? "https://dapi.kakao.com/v2/local/search/keyword.json?size=1&query="
                : "https://dapi.kakao.com/v2/local/search/address.json?size=1&query=";
        URL url = new URL(endpoint + URLEncoder.encode(query, StandardCharsets.UTF_8));
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(10_000);
            conn.setRequestProperty("Authorization", "KakaoAK " + kakaoApiKey.trim());
            int status = conn.getResponseCode();
            if (status == 429) throw new IllegalStateException("Kakao 429");
            if (status != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JsonNode docs = objectMapper.readTree(sb.toString()).path("documents");
            if (docs.isArray() && !docs.isEmpty()) {
                JsonNode first = docs.get(0);
                double lon = first.path("x").asDouble(Double.NaN);
                double lat = first.path("y").asDouble(Double.NaN);
                if (!Double.isNaN(lon) && !Double.isNaN(lat)
                        && lon >= 124 && lon <= 132 && lat >= 32 && lat <= 40) {
                    return new double[]{lon, lat};
                }
            }
            return null;
        } finally {
            conn.disconnect();
        }
    }

    /**
     * <b>받아 왔는데 쓸 수 있는 행이 없으면 크게 알린다.</b>
     *
     * <p>원천이 항목 이름을 바꾸면 적재는 "0건" 으로 조용히 끝나고, 로그만 보면 <b>자료가
     * 없는 것</b>과 구분되지 않는다(공원에서 실제로 겪었다). 받은 건수와 <b>실제 항목 이름</b>
     * 을 함께 찍어 두면 그 자리에서 무엇을 고쳐야 하는지 보인다.
     */
    private void warnIfNothingMapped(String label, List<Map<String, Object>> raw, int mappedCount) {
        if (mappedCount > 0 || raw == null || raw.isEmpty()) return;
        log.error("{} 을 {}건 받았는데 쓸 수 있는 행이 0건이다 — 항목 이름이 바뀐 것 같다. 실제 이름: {}",
                label, raw.size(), raw.get(0).keySet());
    }

    /**
     * 응답 한 건 → 어린이집 DTO.
     *
     * <p>영문 이름을 확인할 수 없어 <b>세 꼴을 함께 후보로 둔다</b> — 대문자 스네이크
     * (`CRNAME`) · 소문자 붙여쓰기(`crname`) · 카멜(`crName`). 공원에서 명세는 대문자인데
     * 실제는 카멜이었으므로, 어느 하나로 못 박는 것이 가장 위험하다.
     */
    private List<DaycareInfoDto> mapToDaycareInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        ObjectMapper json = new ObjectMapper();

        return list.stream().map(m -> {
            DaycareInfoDto dto = new DaycareInfoDto();

            dto.setDaycareNm(toStr(first(m, "CRNAME", "crname", "crName", "CHLD_HS_NM", "chldHsNm", "daycareNm")));
            dto.setDaycareSe(toStr(first(m, "CRTYPENAME", "crtypename", "crTypeName", "CHLD_HS_SE", "chldHsSe")));
            dto.setOperStatus(toStr(first(m, "CRSTATUSNAME", "crstatusname", "crStatusName", "OPER_PTCN_NM", "operPtcnNm")));

            dto.setRdnmadr(toStr(first(m, "CRADDR", "craddr", "crAddr", "RDNMADR", "rdnmadr", "LNMADR", "lnmadr")));
            dto.setZipCode(toStr(first(m, "ZIPCODE", "zipcode", "zipCode", "ZIP_CODE")));
            dto.setPhoneNumber(toStr(first(m, "CRTELNO", "crtelno", "crTelno", "PHONE_NUMBER", "phoneNumber")));
            dto.setHomepageUrl(toStr(first(m, "CRHOME", "crhome", "HOMEPAGE_URL", "homepageUrl")));

            dto.setCapacityCnt(toInt(first(m, "CRCAPAT", "crcapat", "crCapat", "FXNUM", "fxnum")));
            dto.setCurrentCnt(toInt(first(m, "CRCHCNT", "crchcnt", "crChcnt", "NOW_NUM", "nowNum")));
            dto.setRoomCnt(toInt(first(m, "NRTRROOMCNT", "nrtrroomcnt", "nrtrRoomCnt")));
            dto.setPlaygrndCnt(toInt(first(m, "PLAYGRNDCNT", "playgrndcnt", "playgrndCnt", "PLGRD_CO", "plgrdCo")));
            dto.setCctvCnt(toInt(first(m, "CCTVINSTLCNT", "cctvinstlcnt", "cctvInstlCnt", "CCTV_INSTL_CO", "cctvInstlCo")));
            dto.setTeacherCnt(toInt(first(m, "CRTEACHERCNT", "crteachercnt", "crTeacherCnt", "TCHR_CO", "tchrCo")));

            dto.setBusYn(toStr(first(m, "CRCOMMUTEVHCLEYN", "crcommutevhcleyn", "COMMUTING_VHCLE_OPER_AT", "commutingVhcleOperAt")));
            dto.setAthrzDate(dateText(first(m, "CRCNFMDT", "crcnfmdt", "crCnfmDt", "ATHRZ_DE", "athrzDe")));
            dto.setReferenceDate(dateText(first(m, "REFERENCE_DATE", "referenceDate", "DATADAY", "dataday")));

            dto.setLat(toDouble(first(m, "LATITUDE", "latitude", "LA", "la", "LAT", "lat")));
            dto.setLon(toDouble(first(m, "LONGITUDE", "longitude", "LO", "lo", "LON", "lon")));

            dto.setDaycareId(spotKeyOf(dto.getDaycareNm(), dto.getLat(), dto.getLon()));

            try {
                dto.setRawJson(json.writeValueAsString(m));
            } catch (Exception e) {
                dto.setRawJson(null);
            }
            return dto;
        })
        // 이름이나 좌표가 없는 행은 버린다(지도에 찍을 수 없다)
        .filter(d -> d.getDaycareNm() != null && !d.getDaycareNm().isBlank()
                && d.getLat() != null && d.getLon() != null)
        .collect(Collectors.toList());
    }

    /**
     * 응답 한 건 → 도서관 DTO.
     *
     * <p>명세의 닫는 시각 이름에 <b>오타</b>가 있다(`WEEKDAY_OPER_COLSE_HHMM`) — 바로잡힐
     * 수도 있어 두 꼴을 함께 후보로 둔다.
     */
    private List<LibraryInfoDto> mapToLibraryInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        ObjectMapper json = new ObjectMapper();

        return list.stream().map(m -> {
            LibraryInfoDto dto = new LibraryInfoDto();

            dto.setLibraryNm(toStr(first(m, "LBRRY_NM", "lbrryNm")));
            dto.setLibrarySe(toStr(first(m, "LBRRY_SE", "lbrrySe")));
            dto.setCtprvnNm(toStr(first(m, "CTPRVN_NM", "ctprvnNm")));
            dto.setSignguNm(toStr(first(m, "SIGNGU_NM", "signguNm")));
            dto.setRdnmadr(toStr(first(m, "RDNMADR", "rdnmadr")));

            dto.setCloseDay(toStr(first(m, "CLOSE_DAY", "closeDay")));
            dto.setWeekdayOpen(toStr(first(m, "WEEKDAY_OPER_OPEN_HHMM", "weekdayOperOpenHhmm")));
            dto.setWeekdayClose(toStr(first(m,
                    "WEEKDAY_OPER_COLSE_HHMM", "weekdayOperColseHhmm",     // 명세에 적힌 오타 꼴
                    "WEEKDAY_OPER_CLOSE_HHMM", "weekdayOperCloseHhmm")));  // 바로잡혔을 때

            dto.setSeatCnt(toInt(first(m, "SEAT_CO", "seatCo")));
            dto.setBookCnt(toInt(first(m, "BOOK_CO", "bookCo")));
            dto.setOperInstttCnt(toInt(first(m, "PBLICTN_CO", "pblictnCo")));
            dto.setNonBookCnt(toInt(first(m, "NONE_BOOK_CO", "noneBookCo")));

            dto.setOperInstitution(toStr(first(m, "OPER_INSTITUTION_NM", "operInstitutionNm")));
            dto.setPhoneNumber(toStr(first(m, "PHONE_NUMBER", "phoneNumber")));
            dto.setHomepageUrl(toStr(first(m, "HOMEPAGE_URL", "homepageUrl")));
            dto.setReferenceDate(dateText(first(m, "REFERENCE_DATE", "referenceDate")));

            dto.setLat(toDouble(first(m, "LATITUDE", "latitude")));
            dto.setLon(toDouble(first(m, "LONGITUDE", "longitude")));

            dto.setLibraryId(spotKeyOf(dto.getLibraryNm(), dto.getLat(), dto.getLon()));

            try {
                dto.setRawJson(json.writeValueAsString(m));
            } catch (Exception e) {
                dto.setRawJson(null);
            }
            return dto;
        })
        .filter(d -> d.getLibraryNm() != null && !d.getLibraryNm().isBlank()
                && d.getLat() != null && d.getLon() != null)
        .collect(Collectors.toList());
    }

    /** 응답 한 건 → 전통시장 DTO. 명세는 카멜인데 공원 사례가 있어 대문자 꼴도 함께 둔다. */
    private List<MarketInfoDto> mapToMarketInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        ObjectMapper json = new ObjectMapper();

        return list.stream().map(m -> {
            MarketInfoDto dto = new MarketInfoDto();

            dto.setMarketNm(toStr(first(m, "MRKT_NM", "mrktNm")));
            dto.setMarketSe(toStr(first(m, "MRKT_TYPE", "mrktType")));
            dto.setEstblCycle(toStr(first(m, "MRKT_ESTBL_CYCLE", "mrktEstblCycle")));

            dto.setRdnmadr(toStr(first(m, "RDNMADR", "rdnmadr")));
            dto.setLnmadr(toStr(first(m, "LNMADR", "lnmadr")));

            dto.setStorCnt(toInt(first(m, "STOR_NUMBER", "storNumber")));
            dto.setTrtmntPrdlst(toStr(first(m, "TRTMNT_PRDLST", "trtmntPrdlst")));
            dto.setUseGcct(toStr(first(m, "USE_GCCT", "useGcct")));
            dto.setToiletYn(toStr(first(m, "PBLIC_TOILET_YN", "pblicToiletYn")));
            dto.setParkingYn(toStr(first(m, "PRKPLCE_YN", "prkplceYn")));
            dto.setEstblYear(toStr(first(m, "ESTBL_YEAR", "estblYear")));

            dto.setPhoneNumber(toStr(first(m, "PHONE_NUMBER", "phoneNumber")));
            dto.setHomepageUrl(toStr(first(m, "HOMEPAGE_URL", "homepageUrl")));
            dto.setInsttNm(toStr(first(m, "instt_nm", "INSTT_NM", "insttNm")));
            dto.setReferenceDate(dateText(first(m, "REFERENCE_DATE", "referenceDate")));

            dto.setLat(toDouble(first(m, "LATITUDE", "latitude")));
            dto.setLon(toDouble(first(m, "LONGITUDE", "longitude")));

            dto.setMarketId(spotKeyOf(dto.getMarketNm(), dto.getLat(), dto.getLon()));

            try {
                dto.setRawJson(json.writeValueAsString(m));
            } catch (Exception e) {
                dto.setRawJson(null);
            }
            return dto;
        })
        .filter(d -> d.getMarketNm() != null && !d.getMarketNm().isBlank()
                && d.getLat() != null && d.getLon() != null)
        .collect(Collectors.toList());
    }

    /**
     * <b>이름 + 좌표</b>로 만드는 기본키(`행복어린이집@37.5012,127.0396`).
     *
     * <p>어린이집 · 도서관 · 전통시장은 <b>원천이 고유번호를 주지 않는다.</b> 공원에서 배운
     * 그대로 좌표를 함께 붙인다 — 같은 이름이 전국에 수십 곳이라(`중앙도서관` ·
     * `중앙시장`) 이름만으로는 서로를 덮어쓴다.
     *
     * <p>공원과 <b>반대로 이름을 넣는다.</b> 공원은 관리번호가 있어 이름을 빼는 쪽이 맞았지만
     * 여기는 번호가 없어 이름을 빼면 열쇠가 좌표뿐이 된다 — 한 건물에 두 시설이 있으면
     * 한쪽이 사라진다. 대신 이름이 고쳐 적히면 새 행이 생기므로 오래 갱신되지 않은 행은
     * `collected_on` 으로 정리한다.
     */
    private static String spotKeyOf(String name, Double lat, Double lon) {
        String base = name == null ? "" : name.trim();
        if (base.length() > 120) base = base.substring(0, 120);   // 키 길이 상한(표의 varchar(200))
        return base + "@" + coordKey(lat) + "," + coordKey(lon);
    }

    private List<FcltInfoDto> mapToFcltInfoDtos(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        return list.stream().map(m -> {
            FcltInfoDto dto = new FcltInfoDto();

            // 1. 식별자 및 숫자/좌표
            dto.setFcltSn(toLong(m.get("fcltSn")));
            dto.setLat(toDouble(m.get("lat")));
            dto.setLon(toDouble(m.get("lon")));

            // 2. 기관 및 시설 기본 정보
            dto.setMngInstCd(toStr(m.get("mngInstCd")));
            dto.setPbadmsStdInstCd(toStr(m.get("pbadmsStdInstCd")));
            dto.setInstNm(toStr(m.get("instNm")));
            dto.setFcltNm(toStr(m.get("fcltNm")));
            dto.setFcltTypeCd(toStr(m.get("fcltTypeCd")));
            dto.setFcltTypeNm(toStr(m.get("fcltTypeNm")));
            dto.setFcltTypeFullNm(toStr(m.get("fcltTypeFullNm")));

            // 3. 주소 정보
            dto.setCtpvNm(toStr(m.get("ctpvNm")));
            dto.setSggNm(toStr(m.get("sggNm")));
            dto.setRoadNmAddr(toStr(m.get("roadNmAddr")));
            dto.setLotnoAddr(toStr(m.get("lotnoAddr")));
            dto.setDaddr(toStr(m.get("daddr")));

            // 4. 담당자 정보
            dto.setPicDeptNm(toStr(m.get("picDeptNm")));
            dto.setPicNm(toStr(m.get("picNm")));
            dto.setPicTelno(toStr(m.get("picTelno")));
            dto.setPicEml(toStr(m.get("picEml")));

            // 5. 이용 정보 및 설명
            dto.setTcbizDayInfo(toStr(m.get("tcbizDayInfo")));
            dto.setUtztnMthdExpln(toStr(m.get("utztnMthdExpln")));
            dto.setUtztnTrgtExpln(toStr(m.get("utztnTrgtExpln")));
            dto.setAcptNopeExpln(toStr(m.get("acptNopeExpln")));
            dto.setIndrSe(toStr(m.get("indrSe")));
            dto.setIndrSeExpln(toStr(m.get("indrSeExpln")));
            dto.setChagfeeYn(toStr(m.get("chagfeeYn")));
            dto.setUtztnPayExpln(toStr(m.get("utztnPayExpln")));

            // 6. 예약 및 운영 정보
            dto.setRsvtPsbltyYn(toStr(m.get("rsvtPsbltyYn")));
            dto.setRsvtMthdExpln(toStr(m.get("rsvtMthdExpln")));
            dto.setSiteUrl(toStr(m.get("siteUrl")));

            // 7. 운영 시간 정보
            dto.setWeekdaysTmSe(toStr(m.get("weekdaysTmSe")));
            dto.setWeekdaysTmExpln(toStr(m.get("weekdaysTmExpln")));
            dto.setSatTmSe(toStr(m.get("satTmSe")));
            dto.setSatTmExpln(toStr(m.get("satTmExpln")));
            dto.setHldyTmSe(toStr(m.get("hldyTmSe")));
            dto.setHldyTmExpln(toStr(m.get("hldyTmExpln")));

            // 8. 관리감독 및 예약 방법 구분
            dto.setSprvsnType(toStr(m.get("sprvsnType")));
            dto.setSprvsnTypeExpln(toStr(m.get("sprvsnTypeExpln")));
            dto.setSprvsnNm(toStr(m.get("sprvsnNm")));

            dto.setRsvtMthdSiteYn(toStr(m.get("rsvtMthdSiteYn")));
            dto.setRsvtMthdTelYn(toStr(m.get("rsvtMthdTelYn")));
            dto.setRsvtMthdEmlYn(toStr(m.get("rsvtMthdEmlYn")));
            dto.setRsvtMthdDocYn(toStr(m.get("rsvtMthdDocYn")));
            dto.setRsvtMthdEtcYn(toStr(m.get("rsvtMthdEtcYn")));
            dto.setRsvtMthdEtcExpln(toStr(m.get("rsvtMthdEtcExpln")));

            // 9. 첨부파일 (JSON 변환 또는 String 저장)
            Object filesObj = m.get("files");
            if (filesObj != null) {
                // Jackson / Gson 등의 라이브러리로 JSON String 변환 후 저장 권장
                // 예: dto.setFiles(objectMapper.writeValueAsString(filesObj));
                dto.setFiles(filesObj.toString());
            }

            return dto;
        }).collect(Collectors.toList());
    }



}
