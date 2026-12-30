package com.example.scheduler.controller;

import com.example.scheduler.dto.BusCityInfoDto;
import com.example.scheduler.dto.SggInfoDto;
import com.example.scheduler.service.ApisDataService;
import com.example.scheduler.service.CommonService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static com.example.scheduler.util.DataConverter.xmlToList;

@Slf4j
@RestController
@Transactional
public class ApisDataSchedulerController {
    @Value("${apikey.apis}")
    private String apisServiceKey;

    /**
     * 공공데이터포털 호출 사이에 쉬는 시간(ms).
     *
     * <p>예전에는 페이지 사이에만 50ms 를 쉬고 지역 사이에는 쉬지 않아, 짧은 시간에 수백 건을 쏘다가
     * <b>429(호출 과다)</b> 에 걸렸다(2026-10-06 백필 중 실제 발생 — 한 지역에 재시도로 1분씩 쓰다가
     * 결국 건너뛰어 그 달 데이터가 빠졌다). 그래서 간격을 설정값으로 빼고 기본을 넉넉히 둔다.
     * 급할 때만 `-Dapis.request-delay-ms=100` 처럼 낮출 것.
     */
    @Value("${apis.request-delay-ms:300}")
    private long requestDelayMs;

    /**
     * 학교 수집이 부를 공공데이터포털 주소.
     *
     * <p><b>코드가 아니라 설정값이다</b>(2026-12-09). 표준데이터는 같은 계열이라도 주소 끝이
     * 데이터마다 다르고(`..._elesch_atndskl_zn_api` 처럼), 개편 때 바뀌기도 한다 —
     * 주소가 틀리면 코드를 고쳐 다시 빌드할 것이 아니라 `SCHOOL_API_BASE_URL` 만 바꾸면 된다.
     * 포털의 <b>활용신청 상세 화면에 적힌 "요청주소"</b> 를 그대로 넣을 것.
     */
    @Value("${school.api.base-url:https://api.data.go.kr/openapi/tn_pubr_public_elesch_mskul_lc_api}")
    private String schoolApiBaseUrl;

    /**
     * 공원 수집이 부를 공공데이터포털 주소(전국도시공원정보표준데이터).
     *
     * <p>학교와 같은 이유로 <b>설정값</b>이다 — 바꿀 때는 `PARK_API_BASE_URL` 만 고친다.
     */
    @Value("${daycare.api.base-url:https://api.data.go.kr/openapi/tn_pubr_public_child_house_api}")
    private String daycareApiBaseUrl;

    @Value("${library.api.base-url:https://api.data.go.kr/openapi/tn_pubr_public_lbrry_api}")
    private String libraryApiBaseUrl;

    @Value("${market.api.base-url:https://api.data.go.kr/openapi/tn_pubr_public_trdit_mrkt_api}")
    private String marketApiBaseUrl;

    @Value("${mart.api.base-url:https://apis.data.go.kr/1741000/large_scale_retail_stores/info}")
    private String martApiBaseUrl;

    @Value("${park.api.base-url:https://api.data.go.kr/openapi/tn_pubr_public_cty_park_info_api}")
    private String parkApiBaseUrl;

    /**
     * 예비 서비스 키. 주 키의 한도가 떨어졌을 때 대신 쓴다(쉼표로 여러 개도 가능).
     *
     * <p><b>한도는 키마다, 그리고 엔드포인트마다 따로 매겨진다</b>(2026-10-07 확인).
     * 같은 키로 매매는 429 인데 전월세는 200 이 나오고, 다른 키로는 매매도 200 이 나왔다.
     * 그래서 "키가 막혔다"를 전체 차단으로 보면 안 되고, <b>쓰려는 엔드포인트마다</b> 확인해야 한다.
     * 값은 저장소에 적지 말고 환경변수 `APIS_SERVICE_KEY_2` 로 넣을 것(이 저장소는 public).
     */
    @Value("${apikey.apis2:}")
    private String apisServiceKeyAlt;

    /**
     * 이번 수집에서 쓰기로 고른 키. 한 번의 요청(스레드) 안에서만 유효하다.
     * 데일리 cron 과 백필이 동시에 돌 수 있어 인스턴스 필드로 두면 서로 덮어쓴다.
     */
    private final ThreadLocal<String> activeServiceKey = new ThreadLocal<>();

    /** 설정된 키 목록(주 키 → 예비 키). 빈 값·중복은 버린다. */
    private List<String> candidateServiceKeys() {
        List<String> keys = new ArrayList<>();
        for (String raw : (apisServiceKey + "," + apisServiceKeyAlt).split(",")) {
            String key = raw == null ? "" : raw.trim();
            if (!key.isEmpty() && !keys.contains(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    /**
     * 수집을 시작하기 전에 <b>그 엔드포인트에서 실제로 되는 키</b>를 골라 둔다.
     *
     * <p>한 건만 요청해 보고 응답이 오면 그 키를 쓴다. 한도가 떨어진 키는 429 를 주므로 다음 키로 넘어간다.
     * 수백 번 호출하다 중간에 막혀 그 달 데이터가 빠지는 것보다, 시작 전에 1~2번 더 부르는 편이 싸다.
     * 되는 키가 없으면 주 키를 그대로 쓴다 — 그러면 수집이 429 로 건너뛰고, 그 사실이 `skipped` 로 올라가
     * 백필 드라이버가 기다렸다 다시 시도한다(조용히 넘어가지 않는다).
     *
     * @param baseUrl 쓰려는 엔드포인트. 한도가 엔드포인트별이라 반드시 같은 주소로 확인해야 한다
     */
    private void selectServiceKeyFor(String baseUrl) {
        List<String> keys = candidateServiceKeys();
        if (keys.size() <= 1) {
            activeServiceKey.set(keys.isEmpty() ? null : keys.get(0));
            return;
        }

        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            if (probeKey(baseUrl, key)) {
                if (i > 0) {
                    log.warn("주 서비스 키의 한도가 떨어져 예비 키 {}번으로 수집합니다: {}", i + 1, baseUrl);
                } else {
                    log.info("서비스 키 1번으로 수집합니다: {}", baseUrl);
                }
                activeServiceKey.set(key);
                return;
            }
            log.warn("서비스 키 {}번은 이 엔드포인트에서 쓸 수 없습니다(한도 소진 등): {}", i + 1, baseUrl);
        }

        log.error("설정된 키 {}개가 모두 이 엔드포인트에서 막혀 있습니다: {}", keys.size(), baseUrl);
        activeServiceKey.set(keys.get(0));
    }

    /** 키 한 개로 한 건만 요청해 본다. 200 이면 쓸 수 있는 키다. */
    private boolean probeKey(String baseUrl, String key) {
        String probeKeyParam = key.contains("%")
                ? key
                : URLEncoder.encode(key, java.nio.charset.StandardCharsets.UTF_8);
        StringBuilder url = new StringBuilder(baseUrl)
                .append("?serviceKey=").append(probeKeyParam)
                .append("&LAWD_CD=11110")
                .append("&DEAL_YMD=").append(LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyyMM")))
                .append("&pageNo=1&numOfRows=1");
        Map<String, Object> response = xmlToList(url);
        return response != null && !response.isEmpty() && response.get("body") != null;
    }

    /** 호출 간격 쉬기. 인터럽트는 삼키지 않고 플래그를 되살려 상위 루프가 멈출 수 있게 한다. */
    private void pauseBetweenCalls() {
        if (requestDelayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(requestDelayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    private static ApisDataService apisDataService;
    private static CommonService commonService;
    public ApisDataSchedulerController(ApisDataService apisDataService,
                                       CommonService commonService) {
        this.apisDataService = apisDataService;
        this.commonService = commonService;
    }
    @RequestMapping("/apis/test")
    public String test() {
        return "test";
    }
    /**
     * 공공데이터포털에 붙일 serviceKey 를 만든다.
     *
     * <p><b>이미 인코딩된 키(% 포함)를 또 인코딩하면 공공데이터포털이 403 을 돌려준다.</b>
     * 실제로 2025-12 에 그렇게 멈췄다 — 키가 인코딩된 형태로 바뀐 뒤, 키를 무조건
     * {@code URLEncoder.encode} 하던 수집(약국·병원·아파트 매매·아파트 전월세)이 전부 403 이 되고,
     * 이 검사를 하던 버스 노선 수집만 계속 동작했다.
     * 그래서 모든 수집이 이 메서드 하나만 쓰도록 모았다. <b>여기 말고 다른 곳에서 키를 인코딩하지 말 것.</b>
     */
    /** 평소 수집 범위 — 이번 달과 지난 달. 실거래 신고가 늦게 들어오므로 지난 달도 다시 받는다. */
    private List<String> defaultMonths() {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMM");
        LocalDate now = LocalDate.now();
        return List.of(now.format(formatter), now.minusMonths(1).format(formatter));
    }

    /**
     * 백필용 월 목록(`yyyyMM`)을 만든다. from·to 를 안 주면 {@link #defaultMonths()} 와 같다.
     * to 를 빼면 이번 달까지, from 을 빼면 to 한 달만 받는다.
     * 거꾸로 주면(from > to) 바꿔서 쓰고, 형식이 틀리면 그 자리에서 알려 준다.
     */
    private List<String> monthRange(String from, String to) {
        if ((from == null || from.isBlank()) && (to == null || to.isBlank())) {
            return defaultMonths();
        }
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMM");
        YearMonth start = parseMonth(from, YearMonth.now(), formatter);
        YearMonth end = parseMonth(to, YearMonth.now(), formatter);
        if (start.isAfter(end)) {
            YearMonth swap = start;
            start = end;
            end = swap;
        }
        List<String> months = new ArrayList<>();
        for (YearMonth m = start; !m.isAfter(end); m = m.plusMonths(1)) {
            months.add(m.format(formatter));
        }
        return months;
    }

    private YearMonth parseMonth(String raw, YearMonth fallback, DateTimeFormatter formatter) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return YearMonth.parse(raw.trim(), formatter);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("기간은 yyyyMM 형식이어야 합니다(예: 202601). 받은 값: " + raw);
        }
    }

    private String serviceKeyParam() {
        // selectServiceKeyFor() 로 고른 키가 있으면 그것을, 없으면 주 키를 쓴다.
        String key = activeServiceKey.get();
        if (key == null || key.isEmpty()) {
            key = apisServiceKey;
        }
        return key.contains("%")
                ? key
                : URLEncoder.encode(key, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * 공공데이터포털에서 버스노선정보 데이터를 DB에 저장하는 기능
     * 대상 레이어 : (CCTV)
     * 업데이트 시간 : 매일 00시 40분
     */
    @Scheduled(cron = "0 40 00 * * *")
    @RequestMapping("/apis/bus/busRouteInfo")
    public void busRouteInfo() {
        final int pageSize = 1000; // TAGO 권장 최대
        final String cityListBase  = "https://apis.data.go.kr/1613000/BusRouteInfoInqireService/getCtyCodeList";
        final String routeListBase = "https://apis.data.go.kr/1613000/BusRouteInfoInqireService/getRouteNoList";

        String keyParam = serviceKeyParam();

        try {
            /* 1) 도시코드 목록 수집 */
            StringBuilder cityUrlBuilder = new StringBuilder(cityListBase)
                    .append("?serviceKey=").append(keyParam)
                    .append("&_type=json");

            List<Map<String, Object>> cityItems = busRouteInfoToList(cityUrlBuilder);
            int insertedCities = apisDataService.insertApisBusCityInfo(cityItems);
            System.out.println("도시코드 수집/삽입: " + cityItems.size() + " / " + insertedCities);

            /* 2) DB에서 도시 목록 조회 */
            List<BusCityInfoDto> cities = apisDataService.selectApisBusCityInfo();

            /* 3) 도시별 노선번호 목록 전량 페이징 수집 */
            List<Map<String, Object>> totalBusRouteInfo = new ArrayList<>();

            for (BusCityInfoDto city : cities) {
                int pageNo = 1;
                while (true) {
                    StringBuilder routeUrlBuilder = new StringBuilder(routeListBase)
                            .append("?serviceKey=").append(keyParam)     // 첫 파라미터는 ?
                            .append("&pageNo=").append(pageNo)           // 이후는 모두 &
                            .append("&numOfRows=").append(pageSize)
                            .append("&cityCode=").append(city.getCityCode())
                            .append("&_type=json");

                    // 기존 파서 그대로 사용: response/body/items/item → List<Map<String,Object>>
                    List<Map<String, Object>> pageItems = busRouteInfoToList(routeUrlBuilder);

                    if (pageItems == null || pageItems.isEmpty()) break;

                    // ⚠️ bus_route_info에 city_code / city_name 컬럼을 넣었으므로, 매 항목에 주입
                    for (Map<String, Object> m : pageItems) {
                        m.put("citycode", city.getCityCode());
                        m.put("CITYCODE", city.getCityCode()); // 매핑 헬퍼가 first(...)로 대소문자 모두 보게 했으면 굳이 둘 다는 필요없지만 안전하게
                        if (city.getCityName() != null) {
                            m.put("cityname", city.getCityName());
                            m.put("CITYNAME", city.getCityName());
                        }
                    }

                    totalBusRouteInfo.addAll(pageItems);

                    System.out.printf("도시 %s(%s) page=%d 수집누계=%d%n",
                            city.getCityName(), city.getCityCode(), pageNo, totalBusRouteInfo.size());

                    if (pageItems.size() < pageSize) break; // 마지막 페이지
                    pageNo++;
                }
            }

            System.out.println("총 노선 개수(누계): " + totalBusRouteInfo.size());

            /* 4) DB 적재: 청크 분할 권장 (예: 5000건) */
            int insertedRoutes = apisDataService.insertApisBusRouteInfo(totalBusRouteInfo);
            System.out.println("노선 삽입 건수: " + insertedRoutes);

        } catch (Exception e) {
            log.error("busRouteInfo 수집 실패", e);
        }
    }

    /**
     * 공공데이터포털에서 전국 약국 정보 데이터를 DB에 저장하는 기능
     * 대상 레이어 : (약국)
     * 업데이트 시간 : 매일 01시 20분
     */
    @Scheduled(cron = "0 20 01 * * *")
    @RequestMapping("/apis/amenities/pharmacy")
    public void pharmacy() {
        final int requestPerPage = 10000; // 요청할 페이지당 건수
        final String base = "https://apis.data.go.kr/B552657/ErmctInsttInfoInqireService/getParmacyFullDown";

        List<Map<String, Object>> totalData = new ArrayList<>();
        try {
            // 1) 첫 페이지 요청
            StringBuilder first = new StringBuilder(base)
                    .append("?serviceKey=").append(serviceKeyParam())
                    .append("&pageNo=1")
                    .append("&numOfRows=").append(requestPerPage);

            Map<String, Object> page1Response = xmlToList(first);
            if (page1Response == null || page1Response.isEmpty()) {
                log.warn("약국 API 첫 페이지 응답이 비어 있습니다.");
                return;
            }

            // XML 응답에서 메타 정보 추출
            Map<String, Object> body = (Map<String, Object>) page1Response.get("body");
            if (body == null) {
                log.warn("응답에서 body를 찾을 수 없습니다.");
                return;
            }

            int totalCount = toInt(body.get("totalCount"));
            int numOfRows = toInt(body.get("numOfRows")); // 실제 요청된 페이지 크기

            // items에서 실제 데이터 추출
            Map<String, Object> items = (Map<String, Object>) body.get("items");
            List<Map<String, Object>> data1 = new ArrayList<>();

            if (items != null) {
                Object itemData = items.get("item");
                if (itemData instanceof List) {
                    data1 = (List<Map<String, Object>>) itemData;
                } else if (itemData instanceof Map) {
                    // item이 하나만 있는 경우
                    data1.add((Map<String, Object>) itemData);
                }
            }

            totalData.addAll(data1);

            // 실제 페이지당 건수 계산 (fallback 로직)
            int respPerPage = numOfRows > 0 ? numOfRows : data1.size();
            if (respPerPage <= 0) respPerPage = requestPerPage; // 최종 fallback

            int totalPages = (int) Math.ceil((double) totalCount / respPerPage);

            log.info("약국 데이터 수집 시작 - 총 {}건, 예상 {}페이지 (첫 페이지: {}건 수집)",
                    totalCount, totalPages, data1.size());
            log.info("누계: {} / 총 {} (page=1, currentCount={}, respPerPage={})",
                    totalData.size(), totalCount, data1.size(), respPerPage);

            // 2) 2페이지부터 마지막 페이지까지 수집
            for (int currentPageNo = 2; currentPageNo <= totalPages; currentPageNo++) {
                StringBuilder urlBuilder = new StringBuilder(base)
                        .append("?serviceKey=").append(serviceKeyParam())
                        .append("&pageNo=").append(currentPageNo)
                        .append("&numOfRows=").append(requestPerPage);

                Map<String, Object> pageNResponse = xmlToList(urlBuilder);
                if (pageNResponse == null || pageNResponse.isEmpty()) {
                    log.warn("페이지 {}의 응답이 비어 있습니다. 수집을 중단합니다.", currentPageNo);
                    break;
                }
                // 응답에서 데이터 추출
                Map<String, Object> pageBody = (Map<String, Object>) pageNResponse.get("body");
                if (pageBody == null) {
                    log.warn("페이지 {}에서 body를 찾을 수 없습니다.", currentPageNo);
                    break;
                }
                Map<String, Object> pageItems = (Map<String, Object>) pageBody.get("items");
                List<Map<String, Object>> dataN = new ArrayList<>();

                if (pageItems != null) {
                    Object itemData = pageItems.get("item");
                    if (itemData instanceof List) {
                        dataN = (List<Map<String, Object>>) itemData;
                    } else if (itemData instanceof Map) {
                        dataN.add((Map<String, Object>) itemData);
                    }
                }

                totalData.addAll(dataN);

                log.info("누계: {} / 총 {} (page={}, currentCount={})",
                        totalData.size(), totalCount, currentPageNo, dataN.size());

                // API 호출 제한을 고려한 대기 시간 (선택사항)
                try {
                    Thread.sleep(100); // 100ms 대기
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            log.info("약국 데이터 수집 완료 - 총 {}건 수집", totalData.size());

            System.out.println(totalData);

            int inserted = apisDataService.insertPharmacy(totalData);
        } catch (Exception e) {
            log.error("약국 정보 수집 실패", e);
            throw new RuntimeException("약국 API 데이터 수집 중 오류 발생", e);
        }
    }

    /**
     * 공공데이터포털에서 전국 병원 정보 데이터를 DB에 저장하는 기능
     * 대상 레이어 : (병원)
     * 업데이트 시간 : 매일 01시 40분
     */
    @Scheduled(cron = "0 40 01 * * *")
    @RequestMapping("/apis/amenities/hospital")
    public void hospital() {
        final int requestPerPage = 10000; // 요청할 페이지당 건수
        final String base = "https://apis.data.go.kr/B552657/HsptlAsembySearchService/getHsptlMdcncFullDown";

        List<Map<String, Object>> totalData = new ArrayList<>();
        try {
            // 1) 첫 페이지 요청
            StringBuilder first = new StringBuilder(base)
                    .append("?serviceKey=").append(serviceKeyParam())
                    .append("&pageNo=1")
                    .append("&numOfRows=").append(requestPerPage);

            Map<String, Object> page1Response = xmlToList(first);
            if (page1Response == null || page1Response.isEmpty()) {
                log.warn("병원 API 첫 페이지 응답이 비어 있습니다.");
                return;
            }

            // XML 응답에서 메타 정보 추출
            Map<String, Object> body = (Map<String, Object>) page1Response.get("body");
            if (body == null) {
                log.warn("응답에서 body를 찾을 수 없습니다.");
                return;
            }

            int totalCount = toInt(body.get("totalCount"));
            int numOfRows = toInt(body.get("numOfRows")); // 실제 요청된 페이지 크기

            // items에서 실제 데이터 추출
            Map<String, Object> items = (Map<String, Object>) body.get("items");
            List<Map<String, Object>> data1 = new ArrayList<>();

            if (items != null) {
                Object itemData = items.get("item");
                if (itemData instanceof List) {
                    data1 = (List<Map<String, Object>>) itemData;
                } else if (itemData instanceof Map) {
                    // item이 하나만 있는 경우
                    data1.add((Map<String, Object>) itemData);
                }
            }

            totalData.addAll(data1);

            // 실제 페이지당 건수 계산 (fallback 로직)
            int respPerPage = numOfRows > 0 ? numOfRows : data1.size();
            if (respPerPage <= 0) respPerPage = requestPerPage; // 최종 fallback

            int totalPages = (int) Math.ceil((double) totalCount / respPerPage);

            log.info("병원 데이터 수집 시작 - 총 {}건, 예상 {}페이지 (첫 페이지: {}건 수집)",
                    totalCount, totalPages, data1.size());
            log.info("누계: {} / 총 {} (page=1, currentCount={}, respPerPage={})",
                    totalData.size(), totalCount, data1.size(), respPerPage);

            // 2) 2페이지부터 마지막 페이지까지 수집
            for (int currentPageNo = 2; currentPageNo <= totalPages; currentPageNo++) {
                StringBuilder urlBuilder = new StringBuilder(base)
                        .append("?serviceKey=").append(serviceKeyParam())
                        .append("&pageNo=").append(currentPageNo)
                        .append("&numOfRows=").append(requestPerPage);

                Map<String, Object> pageNResponse = xmlToList(urlBuilder);
                if (pageNResponse == null || pageNResponse.isEmpty()) {
                    log.warn("페이지 {}의 응답이 비어 있습니다. 수집을 중단합니다.", currentPageNo);
                    break;
                }
                // 응답에서 데이터 추출
                Map<String, Object> pageBody = (Map<String, Object>) pageNResponse.get("body");
                if (pageBody == null) {
                    log.warn("페이지 {}에서 body를 찾을 수 없습니다.", currentPageNo);
                    break;
                }
                Map<String, Object> pageItems = (Map<String, Object>) pageBody.get("items");
                List<Map<String, Object>> dataN = new ArrayList<>();

                if (pageItems != null) {
                    Object itemData = pageItems.get("item");
                    if (itemData instanceof List) {
                        dataN = (List<Map<String, Object>>) itemData;
                    } else if (itemData instanceof Map) {
                        dataN.add((Map<String, Object>) itemData);
                    }
                }

                totalData.addAll(dataN);

                log.info("누계: {} / 총 {} (page={}, currentCount={})",
                        totalData.size(), totalCount, currentPageNo, dataN.size());

                // API 호출 제한을 고려한 대기 시간 (선택사항)
                try {
                    Thread.sleep(100); // 100ms 대기
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            log.info("병원 데이터 수집 완료 - 총 {}건 수집", totalData.size());

            System.out.println(totalData);

            int inserted = apisDataService.insertHospital(totalData);
        } catch (Exception e) {
            log.error("병원 정보 수집 실패", e);
            throw new RuntimeException("병원 API 데이터 수집 중 오류 발생", e);
        }
    }

    /**
     * 공공데이터포털에서 전국 버스 정류장 위치 정보 데이터를 DB에 저장하는 기능
     * 대상 레이어 : (CCTV)
     * 업데이트 시간 : 매일 01시 00분
     * 기타사항 : 공공데이터포털 스펙 아웃으로 api가 아닌 excel 다운로드해서 갱신해야함
     */
//    @Scheduled(cron = "0 00 01 * * *")
//    @RequestMapping("/apis/bus/busStopLocation")
//    public void busStopLocation() {
//        final int requestPerPage = 10000; // 권장: 1000 (ODcloud 상한)
//        final String base = "https://api.odcloud.kr/api/15067528/v1/uddi:ed6d9b4d-96cc-4e2a-85b3-98769395fc87";
//
//        List<Map<String, Object>> totalData = new ArrayList<>();
//        try {
//            // 1) 첫 페이지
//            StringBuilder first = new StringBuilder(base)
//                    .append("?serviceKey=").append(serviceKeyParam())
//                    .append("&page=1")
//                    .append("&perPage=").append(requestPerPage)
//                    .append("&returnType=json");
//
//            Map<String, Object> page1 = busStopLocationToList(first);
//            if (page1 == null || page1.isEmpty()) {
//                log.warn("ODcloud 첫 페이지 응답이 비어 있습니다.");
//                return;
//            }
//
//            int totalCount   = toInt(page1.get("totalCount"));
//            int respPerPage  = toInt(page1.get("perPage"));         // 서버가 실제로 적용한 perPage
//            int currentCount = toInt(page1.get("currentCount"));    // 이번 페이지 건수
//            if (respPerPage <= 0) respPerPage = currentCount;       // fallback
//            if (respPerPage <= 0) respPerPage = getDataSize(page1); // 최종 fallback
//
//            int totalPages = (int) Math.ceil((double) totalCount / respPerPage);
//
//            List<Map<String, Object>> data1 =
//                    (List<Map<String, Object>>) page1.getOrDefault("data", Collections.emptyList());
//            totalData.addAll(data1);
//
//            log.info("누계: {} / 총 {} (page=1, currentCount={}, respPerPage={})",
//                    totalData.size(), totalCount, currentCount, respPerPage);
//
//            // 2) 2 ~ totalPages
//            for (int pageNo = 2; pageNo <= totalPages; pageNo++) {
//                StringBuilder urlBuilder = new StringBuilder(base)
//                        .append("?serviceKey=").append(serviceKeyParam())
//                        .append("&page=").append(pageNo)
//                        .append("&perPage=").append(requestPerPage) // 요청은 1000으로 고정
//                        .append("&returnType=json");
//
//                Map<String, Object> pageN = busStopLocationToList(urlBuilder);
//                if (pageN == null || pageN.isEmpty()) break;
//
//                List<Map<String, Object>> dataN =
//                        (List<Map<String, Object>>) pageN.getOrDefault("data", Collections.emptyList());
//                if (dataN.isEmpty()) break;
//
//                totalData.addAll(dataN);
//
//                log.info("누계: {} / 총 {} (page={}, currentCount={})",
//                        totalData.size(), totalCount, pageNo, toInt(pageN.get("currentCount")));
//            }
//
//            // 대량이면 여기서 바로 INSERT 말고, 청크(예: 5000개) 단위로 배치 INSERT 권장
//            int inserted = apisDataService.insertBusStopLocations(totalData);
//            // log.info("총 수집: {}건, 삽입: {}건", total.size(), inserted);
//
//        } catch (Exception e) {
//            log.error("busInfo 수집 실패", e);
//        }
//    }     
    /**
     * 공공데이터포털에서 국토교통부_아파트 매매 실거래가 상세 자료 정보 데이터를 DB에 저장하는 기능
     * 대상 데이터 : 아파트 실거래가 속성정보
     * 업데이트 시간 : 매일 06시 00분
     */
    @Scheduled(cron = "0 0 06 * * *")
    public void aptTrades() {
        collectAptTrades(defaultMonths(), null);
    }

    /**
     * 아파트 매매 백필 — 빠진 기간을 손으로 받을 때 쓴다.
     *
     * <pre>
     * GET /scheduler/apis/housing/aptTrades?from=202601&amp;to=202610
     * </pre>
     *
     * 인자를 안 주면 평소(이번 달 + 지난 달)와 같다. 한 번에 긴 기간을 주면
     * (개월 × 251 시군구 × 페이지) 호출이라 공공데이터포털 일일 트래픽 한도에 걸릴 수 있으니
     * <b>몇 달씩 나눠</b> 부를 것. 같은 달을 다시 받아도 유니크 인덱스 + ON CONFLICT 로 중복은 안 쌓인다.
     */
    @RequestMapping("/apis/housing/aptTrades")
    public Map<String, Object> aptTradesBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[매매 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectAptTrades(months, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[매매 백필] 완료 — 새로 적재 {}건", inserted);
        if (skipped > 0) {
            log.warn("[{}] 호출 한도 등으로 {}건의 요청을 건너뛰었습니다 — 이 구간은 데이터가 빠졌을 수 있습니다.",
                    "aptTrades", skipped);
        }
        return Map.of("dataset", "aptTrades", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /**
     * @return 이번 호출로 <b>새로 들어간</b> 행 수. 유니크 인덱스 + ON CONFLICT DO NOTHING 때문에
     *         이미 있는 거래는 세지 않는다. 과거로 거슬러 가는 백필에서 "이 구간은 더 받을 게 없다"를
     *         판단하는 기준이 이 값이다(scripts/estate-backfill.ps1).
     */
    private int collectAptTrades(List<String> targetMonths, String sggFilter) {
        int insertedTotal = 0;
        final int requestPerPage = 10000;
        final String base = "https://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev";

        // 한도는 키마다·엔드포인트마다 따로다. 시작 전에 이 주소에서 되는 키를 골라 둔다.
        selectServiceKeyFor(base);

        try {
            List<SggInfoDto> sggList = filterSgg(commonService.selectSggList(), sggFilter);
            sggList.sort(java.util.Comparator.comparing(
                    SggInfoDto::getSggCd, java.util.Comparator.nullsLast(String::compareTo)));

            // [지역별 루프]
            for (SggInfoDto sggData : sggList) {
                String lawdCd = sggData.getSggCd();
                // 원천이 코드를 바꾼 지역(광주 · 전남)은 새 코드로 묻는다. 저장은 옛 코드로 한다(RtmsSggCode).
                String queryCd = com.example.scheduler.util.RtmsSggCode.queryCode(lawdCd);

                // 지역별 데이터를 담을 리스트 (메모리 절약을 위해 지역마다 초기화 추천)
                List<Map<String, Object>> sggTotalData = new ArrayList<>();

                // [날짜별 루프] (이번 달 -> 저번 달 순회)
                for (String dealYmd : targetMonths) {

                    // --- 기존 API 호출 로직 시작 ---
                    StringBuilder first = new StringBuilder(base)
                            .append("?serviceKey=").append(serviceKeyParam())
                            .append("&LAWD_CD=").append(queryCd)
                            .append("&DEAL_YMD=").append(dealYmd) // 수정된 날짜 변수 사용
                            .append("&pageNo=1")
                            .append("&numOfRows=").append(requestPerPage);

                    Map<String, Object> page1Response = xmlToList(first);

                    // 데이터가 없거나 에러인 경우 다음 날짜로 넘어감
                    if (page1Response == null || page1Response.isEmpty()) {
                        continue;
                    }

                    Map<String, Object> body = (Map<String, Object>) page1Response.get("body");
                    if (body == null) continue;

                    int totalCount = toInt(body.get("totalCount"));
                    int numOfRows = toInt(body.get("numOfRows"));

                    // items 추출
                    Map<String, Object> items = (Map<String, Object>) body.get("items");
                    List<Map<String, Object>> data1 = new ArrayList<>();

                    if (items != null) {
                        Object itemData = items.get("item");
                        if (itemData instanceof List) {
                            data1 = (List<Map<String, Object>>) itemData;
                        } else if (itemData instanceof Map) {
                            data1.add((Map<String, Object>) itemData);
                        }
                    }

                    sggTotalData.addAll(data1);

                    // 페이지 계산
                    int respPerPage = numOfRows > 0 ? numOfRows : data1.size();
                    if (respPerPage <= 0) respPerPage = requestPerPage;
                    int totalPages = (int) Math.ceil((double) totalCount / respPerPage);

                    log.info("[{}] 지역({}) - {} 데이터 수집: 총 {}건 (예상 페이지: {})",
                            sggData.getSggNm(), lawdCd, dealYmd, totalCount, totalPages);

                    // 2페이지부터 수집
                    for (int currentPageNo = 2; currentPageNo <= totalPages; currentPageNo++) {
                        StringBuilder urlBuilder = new StringBuilder(base)
                                .append("?serviceKey=").append(serviceKeyParam())
                                .append("&LAWD_CD=").append(queryCd)
                                .append("&DEAL_YMD=").append(dealYmd)
                                .append("&pageNo=").append(currentPageNo)
                                .append("&numOfRows=").append(requestPerPage);

                        Map<String, Object> pageNResponse = xmlToList(urlBuilder);
                        if (pageNResponse == null) break;

                        Map<String, Object> pageBody = (Map<String, Object>) pageNResponse.get("body");
                        if (pageBody == null) break;

                        Map<String, Object> pageItems = (Map<String, Object>) pageBody.get("items");
                        if (pageItems == null) break;

                        List<Map<String, Object>> dataN = new ArrayList<>();
                        Object itemData = pageItems.get("item");
                        if (itemData instanceof List) {
                            dataN = (List<Map<String, Object>>) itemData;
                        } else if (itemData instanceof Map) {
                            dataN.add((Map<String, Object>) itemData);
                        }

                        sggTotalData.addAll(dataN);

                        pauseBetweenCalls();
                    }
                } // [날짜 루프 종료]

                // [중요] 한 지역(SGG)의 수집이 끝나면 바로 DB에 넣고 메모리 해제
                if (!sggTotalData.isEmpty()) {
                    log.info(">> DB 저장 시작: 지역코드 {} (건수: {})", lawdCd, sggTotalData.size());
                    com.example.scheduler.util.RtmsSggCode.restoreStoredCodes(sggTotalData);
                    insertedTotal += apisDataService.insertAptTrades(sggTotalData);
                    sggTotalData.clear(); // 메모리 확보
                }

                // 지역을 넘길 때도 쉰다 — 전에는 여기서 안 쉬어 429 에 걸렸다
                pauseBetweenCalls();

            } // [지역 루프 종료]

        } catch (Exception e) {
            log.error("아파트 매매 정보 수집 실패", e);
            throw new RuntimeException("아파트 매매 API 데이터 수집 중 오류 발생", e);
        } finally {
            activeServiceKey.remove();
        }
        return insertedTotal;
    }
    /**
     * 공공데이터포털에서 국토교통부_아파트 전월세 자료 데이터를 DB에 저장하는 기능
     * 대상 데이터 : 아파트 전월세 자료
     * 업데이트 시간 : 매일 06시 00분
     */
    @Scheduled(cron = "0 0 07 * * *")
    public void aptRents() {
        collectAptRents(defaultMonths(), null);
    }

    /**
     * 아파트 전월세 백필. 사용법과 주의는 {@link #aptTradesBackfill(String, String)} 와 같다.
     *
     * <pre>
     * GET /scheduler/apis/housing/aptRents?from=202601&amp;to=202610
     * </pre>
     */
    @RequestMapping("/apis/housing/aptRents")
    public Map<String, Object> aptRentsBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[전월세 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectAptRents(months, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[전월세 백필] 완료 — 새로 적재 {}건", inserted);
        if (skipped > 0) {
            log.warn("[{}] 호출 한도 등으로 {}건의 요청을 건너뛰었습니다 — 이 구간은 데이터가 빠졌을 수 있습니다.",
                    "aptRents", skipped);
        }
        return Map.of("dataset", "aptRents", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /** @return 새로 들어간 행 수. 자세한 설명은 {@link #collectAptTrades(List, String)} 참고. */
    private int collectAptRents(List<String> targetMonths, String sggFilter) {
        int insertedTotal = 0;
        final int requestPerPage = 10000; // 요청할 페이지당 건수
        final String base = "https://apis.data.go.kr/1613000/RTMSDataSvcAptRent/getRTMSDataSvcAptRent";

        // 한도는 키마다·엔드포인트마다 따로다. 시작 전에 이 주소에서 되는 키를 골라 둔다.
        selectServiceKeyFor(base);

        try {
            List<SggInfoDto> sggList = filterSgg(commonService.selectSggList(), sggFilter);
            sggList.sort(java.util.Comparator.comparing(
                    SggInfoDto::getSggCd, java.util.Comparator.nullsLast(String::compareTo)));

            // [지역별 루프]
            for (SggInfoDto sggData : sggList) {
                String lawdCd = sggData.getSggCd();
                // 원천이 코드를 바꾼 지역(광주 · 전남)은 새 코드로 묻는다. 저장은 옛 코드로 한다(RtmsSggCode).
                String queryCd = com.example.scheduler.util.RtmsSggCode.queryCode(lawdCd);

                // 지역별 데이터를 담을 리스트 (메모리 절약을 위해 지역마다 초기화)
                List<Map<String, Object>> sggTotalData = new ArrayList<>();

                // [날짜별 루프] (이번 달 -> 저번 달 순회)
                for (String dealYmd : targetMonths) {

                    // --- API 호출 로직 ---
                    StringBuilder first = new StringBuilder(base)
                            .append("?serviceKey=").append(serviceKeyParam())
                            .append("&LAWD_CD=").append(queryCd)
                            .append("&DEAL_YMD=").append(dealYmd)
                            .append("&pageNo=1")
                            .append("&numOfRows=").append(requestPerPage);

                    Map<String, Object> page1Response = xmlToList(first);

                    // 데이터가 없거나 에러인 경우 다음 날짜로 넘어감
                    if (page1Response == null || page1Response.isEmpty()) {
                        continue;
                    }

                    Map<String, Object> body = (Map<String, Object>) page1Response.get("body");
                    if (body == null) continue;

                    int totalCount = toInt(body.get("totalCount"));
                    int numOfRows = toInt(body.get("numOfRows"));

                    // items 추출
                    Map<String, Object> items = (Map<String, Object>) body.get("items");
                    List<Map<String, Object>> data1 = new ArrayList<>();

                    if (items != null) {
                        Object itemData = items.get("item");
                        if (itemData instanceof List) {
                            data1 = (List<Map<String, Object>>) itemData;
                        } else if (itemData instanceof Map) {
                            data1.add((Map<String, Object>) itemData);
                        }
                    }

                    sggTotalData.addAll(data1);

                    // 페이지 계산
                    int respPerPage = numOfRows > 0 ? numOfRows : data1.size();
                    if (respPerPage <= 0) respPerPage = requestPerPage;
                    int totalPages = (int) Math.ceil((double) totalCount / respPerPage);

                    log.info("[전월세] {} 지역({}) - {} 데이터 수집: 총 {}건 (예상 페이지: {})",
                            sggData.getSggNm(), lawdCd, dealYmd, totalCount, totalPages);

                    // 2페이지부터 수집
                    for (int currentPageNo = 2; currentPageNo <= totalPages; currentPageNo++) {
                        StringBuilder urlBuilder = new StringBuilder(base)
                                .append("?serviceKey=").append(serviceKeyParam())
                                .append("&LAWD_CD=").append(queryCd)
                                .append("&DEAL_YMD=").append(dealYmd)
                                .append("&pageNo=").append(currentPageNo)
                                .append("&numOfRows=").append(requestPerPage);

                        Map<String, Object> pageNResponse = xmlToList(urlBuilder);
                        if (pageNResponse == null) break;

                        Map<String, Object> pageBody = (Map<String, Object>) pageNResponse.get("body");
                        if (pageBody == null) break;

                        Map<String, Object> pageItems = (Map<String, Object>) pageBody.get("items");
                        if (pageItems == null) break;

                        List<Map<String, Object>> dataN = new ArrayList<>();
                        Object itemData = pageItems.get("item");
                        if (itemData instanceof List) {
                            dataN = (List<Map<String, Object>>) itemData;
                        } else if (itemData instanceof Map) {
                            dataN.add((Map<String, Object>) itemData);
                        }

                        sggTotalData.addAll(dataN);

                        pauseBetweenCalls();
                    }
                } // [날짜 루프 종료]

                // [중요] 한 지역(SGG)의 데이터 수집이 끝나면 DB 저장
                if (!sggTotalData.isEmpty()) {
                    log.info(">> DB 저장 시작 (전월세): 지역코드 {} (건수: {})", lawdCd, sggTotalData.size());
                    // [변경] 전월세 전용 Insert 메서드 호출
                    com.example.scheduler.util.RtmsSggCode.restoreStoredCodes(sggTotalData);
                    insertedTotal += apisDataService.insertAptRents(sggTotalData);
                    sggTotalData.clear();
                }

                // 지역을 넘길 때도 쉰다 — 전에는 여기서 안 쉬어 429 에 걸렸다
                pauseBetweenCalls();

            } // [지역 루프 종료]

        } catch (Exception e) {
            log.error("아파트 전월세 정보 수집 실패", e);
            throw new RuntimeException("아파트 전월세 API 데이터 수집 중 오류 발생", e);
        } finally {
            activeServiceKey.remove();
        }
        return insertedTotal;
    }

    /**
     * 공공데이터포털 국토교통부_오피스텔 매매 실거래가 수집 (매일 06:30).
     * 이번 달 + 지난 달을 재조회한다(유니크 인덱스 + ON CONFLICT DO NOTHING 으로 중복 방지).
     */
    @Scheduled(cron = "0 30 06 * * *")
    public void offiTrades() {
        collectOffiDeals(
                "오피스텔 매매",
                "https://apis.data.go.kr/1613000/RTMSDataSvcOffiTrade/getRTMSDataSvcOffiTrade",
                defaultMonths(),
                apisDataService::insertOffiTrades, null);
    }

    /**
     * 오피스텔 매매 수동·백필 수집.
     *
     * <pre>
     * GET /scheduler/apis/housing/offiTrades?from=202601&amp;to=202612
     * </pre>
     */
    @RequestMapping("/apis/housing/offiTrades")
    public Map<String, Object> offiTradesBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[오피스텔 매매 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectOffiDeals(
                "오피스텔 매매",
                "https://apis.data.go.kr/1613000/RTMSDataSvcOffiTrade/getRTMSDataSvcOffiTrade",
                months,
                apisDataService::insertOffiTrades, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[오피스텔 매매 백필] 완료 — 새로 적재 {}건 (건너뜀 {}건)", inserted, skipped);
        return Map.of("dataset", "offiTrades", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /**
     * 공공데이터포털 국토교통부_오피스텔 전월세 수집 (매일 07:30).
     */
    @Scheduled(cron = "0 30 07 * * *")
    public void offiRents() {
        collectOffiDeals(
                "오피스텔 전월세",
                "https://apis.data.go.kr/1613000/RTMSDataSvcOffiRent/getRTMSDataSvcOffiRent",
                defaultMonths(),
                apisDataService::insertOffiRents, null);
    }

    /**
     * 오피스텔 전월세 수동·백필 수집.
     *
     * <pre>
     * GET /scheduler/apis/housing/offiRents?from=202601&amp;to=202612
     * </pre>
     */
    @RequestMapping("/apis/housing/offiRents")
    public Map<String, Object> offiRentsBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[오피스텔 전월세 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectOffiDeals(
                "오피스텔 전월세",
                "https://apis.data.go.kr/1613000/RTMSDataSvcOffiRent/getRTMSDataSvcOffiRent",
                months,
                apisDataService::insertOffiRents, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[오피스텔 전월세 백필] 완료 — 새로 적재 {}건 (건너뜀 {}건)", inserted, skipped);
        return Map.of("dataset", "offiRents", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /**
     * 공공데이터포털 국토교통부_연립다세대 매매 실거래가 수집 (매일 08:00).
     */
    @Scheduled(cron = "0 00 08 * * *")
    public void rhTrades() {
        collectOffiDeals(
                "연립·다세대 매매",
                "https://apis.data.go.kr/1613000/RTMSDataSvcRHTrade2/getRTMSDataSvcRHTrade2",
                defaultMonths(),
                apisDataService::insertRhTrades, null);
    }

    /**
     * 연립·다세대(빌라) 매매 수동·백필 수집.
     *
     * <pre>
     * GET /scheduler/apis/housing/rhTrades?from=202601&amp;to=202612
     * </pre>
     */
    @RequestMapping("/apis/housing/rhTrades")
    public Map<String, Object> rhTradesBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[연립·다세대 매매 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectOffiDeals(
                "연립·다세대 매매",
                "https://apis.data.go.kr/1613000/RTMSDataSvcRHTrade2/getRTMSDataSvcRHTrade2",
                months,
                apisDataService::insertRhTrades, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[연립·다세대 매매 백필] 완료 — 새로 적재 {}건 (건너뜀 {}건)", inserted, skipped);
        return Map.of("dataset", "rhTrades", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /**
     * 공공데이터포털 국토교통부_연립다세대 전월세 수집 (매일 08:30).
     */
    @Scheduled(cron = "0 30 08 * * *")
    public void rhRents() {
        collectOffiDeals(
                "연립·다세대 전월세",
                "https://apis.data.go.kr/1613000/RTMSDataSvcRHRent/getRTMSDataSvcRHRent",
                defaultMonths(),
                apisDataService::insertRhRents, null);
    }

    /**
     * 연립·다세대(빌라) 전월세 수동·백필 수집.
     *
     * <pre>
     * GET /scheduler/apis/housing/rhRents?from=202601&amp;to=202612
     * </pre>
     */
    @RequestMapping("/apis/housing/rhRents")
    public Map<String, Object> rhRentsBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[연립·다세대 전월세 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectOffiDeals(
                "연립·다세대 전월세",
                "https://apis.data.go.kr/1613000/RTMSDataSvcRHRent/getRTMSDataSvcRHRent",
                months,
                apisDataService::insertRhRents, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[연립·다세대 전월세 백필] 완료 — 새로 적재 {}건 (건너뜀 {}건)", inserted, skipped);
        return Map.of("dataset", "rhRents", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /**
     * 공공데이터포털 국토교통부_단독/다가구 매매 실거래가 수집 (매일 09:00).
     */
    @Scheduled(cron = "0 00 09 * * *")
    public void shTrades() {
        collectOffiDeals(
                "단독·다가구 매매",
                "https://apis.data.go.kr/1613000/RTMSDataSvcSHTrade/getRTMSDataSvcSHTrade",
                defaultMonths(),
                apisDataService::insertShTrades, null);
    }

    /**
     * 단독·다가구 매매 수동·백필 수집.
     *
     * <pre>
     * GET /scheduler/apis/housing/shTrades?from=202601&amp;to=202612
     * </pre>
     */
    @RequestMapping("/apis/housing/shTrades")
    public Map<String, Object> shTradesBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[단독·다가구 매매 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectOffiDeals(
                "단독·다가구 매매",
                "https://apis.data.go.kr/1613000/RTMSDataSvcSHTrade/getRTMSDataSvcSHTrade",
                months,
                apisDataService::insertShTrades, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[단독·다가구 매매 백필] 완료 — 새로 적재 {}건 (건너뜀 {}건)", inserted, skipped);
        return Map.of("dataset", "shTrades", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    /**
     * 공공데이터포털 국토교통부_단독/다가구 전월세 수집 (매일 09:30).
     */
    @Scheduled(cron = "0 30 09 * * *")
    public void shRents() {
        collectOffiDeals(
                "단독·다가구 전월세",
                "https://apis.data.go.kr/1613000/RTMSDataSvcSHRent/getRTMSDataSvcSHRent",
                defaultMonths(),
                apisDataService::insertShRents, null);
    }

    /**
     * 단독·다가구 전월세 수동·백필 수집.
     *
     * <pre>
     * GET /scheduler/apis/housing/shRents?from=202601&amp;to=202612
     * </pre>
     */
    @RequestMapping("/apis/housing/shRents")
    public Map<String, Object> shRentsBackfill(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sgg", required = false) String sgg) {
        List<String> months = monthRange(from, to);
        log.info("[단독·다가구 전월세 백필] 대상 {}개월: {}", months.size(), months);
        com.example.scheduler.util.DataConverter.resetSkippedCount();
        int inserted = collectOffiDeals(
                "단독·다가구 전월세",
                "https://apis.data.go.kr/1613000/RTMSDataSvcSHRent/getRTMSDataSvcSHRent",
                months,
                apisDataService::insertShRents, sgg);
        int skipped = com.example.scheduler.util.DataConverter.skippedCount();
        log.info("[단독·다가구 전월세 백필] 완료 — 새로 적재 {}건 (건너뜀 {}건)", inserted, skipped);
        return Map.of("dataset", "shRents", "months", months,
                "monthCount", months.size(), "inserted", inserted, "skipped", skipped);
    }

    @FunctionalInterface
    private interface DealBatchInserter {
        int insert(List<Map<String, Object>> items) throws Exception;
    }

    @SuppressWarnings("unchecked")
    private int collectOffiDeals(
            String label, String base, List<String> targetMonths, DealBatchInserter inserter,
            String sggFilter) {
        int insertedTotal = 0;
        final int requestPerPage = 10000;

        selectServiceKeyFor(base);

        try {
            List<SggInfoDto> sggList = filterSgg(commonService.selectSggList(), sggFilter);
            sggList.sort(java.util.Comparator.comparing(
                    SggInfoDto::getSggCd, java.util.Comparator.nullsLast(String::compareTo)));

            for (SggInfoDto sggData : sggList) {
                String lawdCd = sggData.getSggCd();
                // 원천이 코드를 바꾼 지역(광주 · 전남)은 새 코드로 묻는다. 저장은 옛 코드로 한다(RtmsSggCode).
                String queryCd = com.example.scheduler.util.RtmsSggCode.queryCode(lawdCd);
                List<Map<String, Object>> sggTotalData = new ArrayList<>();

                for (String dealYmd : targetMonths) {
                    StringBuilder first = new StringBuilder(base)
                            .append("?serviceKey=").append(serviceKeyParam())
                            .append("&LAWD_CD=").append(queryCd)
                            .append("&DEAL_YMD=").append(dealYmd)
                            .append("&pageNo=1")
                            .append("&numOfRows=").append(requestPerPage);

                    Map<String, Object> page1Response = xmlToList(first);
                    if (page1Response == null || page1Response.isEmpty()) {
                        continue;
                    }

                    Map<String, Object> body = (Map<String, Object>) page1Response.get("body");
                    if (body == null) continue;

                    int totalCount = toInt(body.get("totalCount"));
                    int numOfRows = toInt(body.get("numOfRows"));

                    Map<String, Object> items = (Map<String, Object>) body.get("items");
                    List<Map<String, Object>> data1 = extractItemList(items);
                    sggTotalData.addAll(data1);

                    int respPerPage = numOfRows > 0 ? numOfRows : data1.size();
                    if (respPerPage <= 0) respPerPage = requestPerPage;
                    int totalPages = (int) Math.ceil((double) totalCount / respPerPage);

                    log.info("[{}] {}({}) - {} 수집: 총 {}건 (페이지 {})",
                            label, sggData.getSggNm(), lawdCd, dealYmd, totalCount, totalPages);

                    for (int currentPageNo = 2; currentPageNo <= totalPages; currentPageNo++) {
                        StringBuilder urlBuilder = new StringBuilder(base)
                                .append("?serviceKey=").append(serviceKeyParam())
                                .append("&LAWD_CD=").append(queryCd)
                                .append("&DEAL_YMD=").append(dealYmd)
                                .append("&pageNo=").append(currentPageNo)
                                .append("&numOfRows=").append(requestPerPage);

                        Map<String, Object> pageNResponse = xmlToList(urlBuilder);
                        if (pageNResponse == null) break;
                        Map<String, Object> pageBody = (Map<String, Object>) pageNResponse.get("body");
                        if (pageBody == null) break;
                        Map<String, Object> pageItems = (Map<String, Object>) pageBody.get("items");
                        if (pageItems == null) break;

                        sggTotalData.addAll(extractItemList(pageItems));
                        pauseBetweenCalls();
                    }
                    pauseBetweenCalls();
                }

                if (!sggTotalData.isEmpty()) {
                    com.example.scheduler.util.RtmsSggCode.restoreStoredCodes(sggTotalData);
                    insertedTotal += inserter.insert(sggTotalData);
                    sggTotalData.clear();
                }

                pauseBetweenCalls();
            }
        } catch (Exception e) {
            log.error("{} 정보 수집 실패", label, e);
            throw new RuntimeException(label + " API 데이터 수집 중 오류 발생", e);
        } finally {
            activeServiceKey.remove();
        }
        return insertedTotal;
    }

    /**
     * 지난 기간 받기에서 시군구를 고른다. {@code sgg} 는 쉼표로 나눈 코드 앞자리다
     * ({@code 29,46} 이면 광주 · 전남, {@code 11680} 이면 강남구 하나). 비우면 전국이다.
     * 평소 수집(cron)은 늘 전국이라 {@code null} 을 넘긴다.
     */
    static List<SggInfoDto> filterSgg(List<SggInfoDto> all, String sgg) {
        List<SggInfoDto> list = new ArrayList<>();
        if (all == null) return list;
        List<String> prefixes = new ArrayList<>();
        if (sgg != null) {
            for (String p : sgg.split(",")) {
                String v = p.trim();
                if (!v.isEmpty()) prefixes.add(v);
            }
        }
        for (SggInfoDto s : all) {
            if (s == null || s.getSggCd() == null) continue;
            if (prefixes.isEmpty() || prefixes.stream().anyMatch(s.getSggCd()::startsWith)) list.add(s);
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractItemList(Map<String, Object> items) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (items == null) return list;
        Object itemData = items.get("item");
        if (itemData instanceof List) {
            list.addAll((List<Map<String, Object>>) itemData);
        } else if (itemData instanceof Map) {
            list.add((Map<String, Object>) itemData);
        }
        return list;
    }

    /**
     * 공공데이터포털에서 <b>전국 초·중·고 학교 위치</b>를 받아 `map.school` 에 저장한다.
     *
     * <p>부동산 지도의 <b>학군</b> 레이어가 읽는다. 원천이 위도·경도를 함께 주므로
     * 지오코딩이 필요 없다(아파트 단지와 다르다).
     *
     * <p><b>매일 03:40</b>(2026-12-09 사용자 요청: "매일매일 신규 추가된 데이터를 추가").
     * 원천은 "매월 초 병합" 이라 바뀌는 날이 드물지만, <b>늦게 알아채는 것보다 매일 보는 쪽이
     * 낫다</b> — 1만 2천 건(12페이지)이라 받는 값이 싸다. 다른 수집(00:20 · 00:40 · 01:20 ·
     * 01:40 · 02:00 · 06:00 · 07:00)과 겹치지 않는 시각이다.
     *
     * <p><b>달라진 것만 받는 방법이 원천에 없다.</b> "이 날짜 이후" 같은 조건을 받지 않아
     * 날마다 전부 받아 덮어쓴다 — 대신 넣을 때 <b>새로 생긴 곳과 원래 있던 곳을 갈라 센다</b>
     * (`xmax = 0`). 그래서 로그의 "새로 들어온 곳" 이 오늘 늘어난 학교 수다.
     *
     * <p><b>처음 한 번은 손으로 부를 것</b> — `GET /scheduler/apis/school/list`.
     * 표를 만든 직후(또는 활용신청 직후)에 다음 03:40 을 기다릴 이유가 없다.
     *
     * <p><b>첫 페이지의 항목 이름을 로그에 한 번 찍는다.</b> 표준데이터는 개편 때 항목 이름이
     * 달라지는데, 이름이 어긋나면 값만 조용히 비어 들어온다 — 로그를 보면 그 자리에서 알 수 있다.
     *
     * @return 오늘 <b>새로 생긴</b> 학교 수(적재한 전체 건수가 아니다)
     */
    @RequestMapping("/apis/school/list")
    @Scheduled(cron = "0 40 03 * * *")
    public int schoolList() throws Exception {
        List<Map<String, Object>> all = collectStandardData(schoolApiBaseUrl, "학교");
        if (all.isEmpty()) return 0;
        return apisDataService.insertSchoolInfo(all);
    }

    /**
     * 공공데이터포털에서 <b>전국 도시공원</b>을 받아 `map.park` 에 저장한다.
     *
     * <p>부동산 지도의 <b>숲세권</b> 레이어와 단지 상세의 "주변 환경" 이 읽는다. 학교와 똑같이
     * 원천이 위도·경도를 함께 주므로 지오코딩이 필요 없고, <b>면적(㎡)과 보유시설 글</b>
     * (운동·유희·편익·교양·기타)이 함께 온다.
     *
     * <p><b>매일 04:40</b> — 학교(03:40)와 한 시간 떨어뜨렸다. 포털에 적힌 갱신주기는 "연간"
     * 이지만 <b>지자체가 올린 자료를 매월 초에 병합</b>하므로, 날마다 보는 쪽이 늦게
     * 알아채는 것보다 낫다. 한 페이지 1,000건이고 개발계정 하루 한도가 10,000회라
     * 전부 받아도 한도에 한참 못 미친다.
     *
     * <p><b>처음 한 번은 손으로 부를 것</b> — `GET /scheduler/apis/park/list`.
     *
     * @return 오늘 <b>새로 생긴</b> 공원 수(적재한 전체 건수가 아니다)
     */
    @RequestMapping("/apis/park/list")
    @Scheduled(cron = "0 40 04 * * *")
    public int parkList() throws Exception {
        List<Map<String, Object>> all = collectStandardData(parkApiBaseUrl, "공원");
        if (all.isEmpty()) return 0;
        return apisDataService.insertParkInfo(all);
    }

    /**
     * 공공데이터포털 <b>표준데이터</b> 한 종류를 끝까지 받아 온다.
     *
     * <p>학교 · 공원 · 어린이집 · 도서관 · 전통시장이 <b>같은 틀</b>이라 한 곳으로 모았다
     * (2026-12-10). 종전에는 수집마다 같은 페이지 반복문이 복사돼 있어, 한 군데를 고치면
     * 나머지가 그대로 남았다.
     *
     * <p>하는 일 세 가지: ① <b>되는 키 고르기</b>(활용신청이 계정·서비스마다 따로 걸린다)
     * ② 페이지 끝까지 반복(한 페이지 1,000건 · 사이에 쉬어 429 를 피한다)
     * ③ <b>첫 페이지의 항목 이름을 로그에 찍기</b> — 원천이 이름을 바꾸면 값만 조용히
     * 비어 들어오는데, 그때 로그만 보면 바로 안다.
     *
     * @param label 로그에 찍을 이름("학교" · "공원" …). 어느 수집인지 가려진다
     */
    private List<Map<String, Object>> collectStandardData(String baseUrl, String label) throws Exception {
        final int requestPerPage = 1000;     // 표준데이터 한 페이지 상한(명세값)
        String serviceKey = pickStandardDataKey(baseUrl, label);

        List<Map<String, Object>> all = new ArrayList<>();
        int pageNo = 1;

        while (true) {
            StringBuilder url = new StringBuilder(baseUrl)
                    .append("?serviceKey=").append(serviceKey)
                    .append("&pageNo=").append(pageNo)
                    .append("&numOfRows=").append(requestPerPage)
                    .append("&type=json");

            List<Map<String, Object>> page = standardDataToList(url, label);
            if (page == null || page.isEmpty()) break;

            if (pageNo == 1) {
                log.info("{} 응답 항목 이름: {}", label, page.get(0).keySet());
            }

            all.addAll(page);
            if (page.size() < requestPerPage) break;
            pageNo++;

            // 짧은 시간에 몰아 쏘면 429(호출 과다)에 걸린다 — 다른 수집과 같은 간격을 쓴다
            Thread.sleep(requestDelayMs);
        }

        log.info("총 수집된 {} 건수: {}", label, all.size());
        return all;
    }

    /**
     * 공공데이터포털에서 <b>전국 어린이집</b>을 받아 `map.daycare` 에 저장한다.
     *
     * <p>부동산 지도의 <b>보육</b> 레이어와 단지 상세의 "주변 환경" 이 읽는다. 학교는 넣었는데
     * <b>초등학교 들어가기 전 아이</b>를 키우는 집에는 이쪽이 먼저다. 위도·경도가 함께 오므로
     * 지오코딩이 필요 없고, <b>정원과 현원</b>이 함께 와 "이 동네는 자리가 있는가" 까지 보인다.
     *
     * <p><b>매일 03:10</b> — 학교(03:40)·공원(04:40)과 겹치지 않게 앞에 둔다.
     *
     * @return 오늘 <b>새로 생긴</b> 어린이집 수
     */
    @RequestMapping("/apis/daycare/list")
    @Scheduled(cron = "0 10 03 * * *")
    public int daycareList() throws Exception {
        List<Map<String, Object>> all = collectStandardData(daycareApiBaseUrl, "어린이집");
        if (all.isEmpty()) return 0;
        return apisDataService.insertDaycareInfo(all);
    }

    /**
     * 공공데이터포털에서 <b>전국 도서관</b>을 받아 `map.library` 에 저장한다.
     *
     * <p>부동산 지도의 <b>교육</b> 묶음이 읽는다. 장서 수 · 좌석 수 · 휴관일 · 평일 운영시간이
     * 함께 와, 같은 "도서관" 이라도 규모가 드러난다.
     *
     * <p><b>매일 05:10</b>.
     *
     * @return 오늘 <b>새로 생긴</b> 도서관 수
     */
    @RequestMapping("/apis/library/list")
    @Scheduled(cron = "0 10 05 * * *")
    public int libraryList() throws Exception {
        List<Map<String, Object>> all = collectStandardData(libraryApiBaseUrl, "도서관");
        if (all.isEmpty()) return 0;
        return apisDataService.insertLibraryInfo(all);
    }

    /**
     * 공공데이터포털에서 <b>전국 전통시장</b>을 받아 `map.market` 에 저장한다.
     *
     * <p>부동산 지도의 <b>생활·편의</b> 묶음이 읽는다. 대형마트는 <b>전국을 아우르는 공개
     * 데이터가 없어</b>(지자체마다 따로 올린다) 장을 보는 곳으로는 이쪽이 전국을 덮는
     * 유일한 자료다. 점포 수 · 취급 품목 · 주차장 여부가 함께 온다.
     *
     * <p><b>매일 05:40</b>.
     *
     * @return 오늘 <b>새로 생긴</b> 전통시장 수
     */
    @RequestMapping("/apis/market/list")
    @Scheduled(cron = "0 40 05 * * *")
    public int marketList() throws Exception {
        List<Map<String, Object>> all = collectStandardData(marketApiBaseUrl, "전통시장");
        if (all.isEmpty()) return 0;
        return apisDataService.insertMarketInfo(all);
    }

    /**
     * 공공데이터포털(행정안전부_생활_대규모점포 조회서비스)에서 <b>전국 영업 중 대규모·준대규모점포</b>
     * (대형마트 · 백화점 · 복합쇼핑몰 · 쇼핑센터 · SSM)를 받아 {@code map.mart} 에 저장한다.
     *
     * <p><b>매일 05:50</b>.
     *
     * @return 오늘 <b>새로 생긴</b> 대규모점포 수
     */
    @RequestMapping("/apis/mart/list")
    @Scheduled(cron = "0 50 05 * * *")
    public int martList() throws Exception {
        List<Map<String, Object>> all = collectLargeRetailStores(martApiBaseUrl, "대규모점포");
        if (all.isEmpty()) return 0;
        return apisDataService.insertMartInfo(all);
    }

    /**
     * 행정안전부 생활 인허가 API(`returnType=json`, `numOfRows=100` 상한, `cond[SALS_STTS_CD::EQ]=01`)를
     * 페이지 단위로 모두 수집한다.
     */
    private List<Map<String, Object>> collectLargeRetailStores(String baseUrl, String label) {
        final int pageSize = 100;
        final String activeCond = "&cond%5BSALS_STTS_CD::EQ%5D=01";
        String keyParam = pickLargeStoreKey(baseUrl, activeCond, label);

        List<Map<String, Object>> all = new ArrayList<>();
        int pageNo = 1;
        while (true) {
            StringBuilder url = new StringBuilder(baseUrl)
                    .append("?serviceKey=").append(keyParam)
                    .append("&pageNo=").append(pageNo)
                    .append("&numOfRows=").append(pageSize)
                    .append("&returnType=json")
                    .append(activeCond);

            List<Map<String, Object>> items = standardDataToList(url, label);
            if (items == null || items.isEmpty()) break;
            all.addAll(items);
            if (items.size() < pageSize) break;
            pageNo++;
            if (requestDelayMs > 0) {
                try {
                    Thread.sleep(Math.min(requestDelayMs, 200L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        log.info("총 수집된 {} 건수: {} ({}페이지)", label, all.size(), pageNo);
        return all;
    }

    private String pickLargeStoreKey(String baseUrl, String activeCond, String label) {
        List<String> keys = candidateServiceKeys();
        for (int i = 0; i < keys.size(); i++) {
            String param = serviceKeyParamOf(keys.get(i));
            try {
                URI uri = new URI(baseUrl + "?serviceKey=" + param
                        + "&pageNo=1&numOfRows=1&returnType=json" + activeCond);
                HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10_000);
                conn.setReadTimeout(20_000);
                int status = conn.getResponseCode();
                conn.disconnect();
                if (status == 200) {
                    log.info("{} 수집: 서비스 키 {}번을 씁니다", label, i + 1);
                    return param;
                }
            } catch (Exception ignored) {
                // 다음 후보 키 시도
            }
            log.warn("{} 수집: 서비스 키 {}번은 이 데이터에 쓸 수 없습니다(활용신청 전이거나 한도 소진)", label, i + 1);
        }
        return serviceKeyParamOf(apisServiceKey);
    }

    /**
     * 표준데이터 수집에 쓸 서비스 키를 고른다 — <b>한 건만 불러 보고 200 이 나오는 키</b>를 쓴다.
     *
     * <p>활용신청이 <b>계정·서비스마다 따로</b>라, 다른 수집이 잘 되는 키라도 이 데이터에는
     * 막혀 있을 수 있다(2026-12-09 실측: 주 키 403 · 예비 키 200). 되는 키가 없으면 주 키를
     * 그대로 돌려줘 **진짜 사유가 로그에 남게** 한다(조용히 0건으로 끝내지 않는다).
     *
     * @param label 로그에 찍을 데이터 이름("학교" · "공원"). 같은 틀을 쓰는 수집이 늘어나도
     *              어느 수집의 키가 막혔는지 로그에서 가려진다
     */
    private String pickStandardDataKey(String baseUrl, String label) {
        List<String> keys = candidateServiceKeys();
        for (int i = 0; i < keys.size(); i++) {
            String param = serviceKeyParamOf(keys.get(i));
            if (standardDataKeyWorks(baseUrl, param)) {
                log.info("{} 수집: 서비스 키 {}번을 씁니다", label, i + 1);
                return param;
            }
            log.warn("{} 수집: 서비스 키 {}번은 이 데이터에 쓸 수 없습니다(활용신청 전이거나 한도 소진)",
                    label, i + 1);
        }
        return serviceKeyParamOf(apisServiceKey);
    }

    /** 키 하나로 한 건만 불러 본다. 200 이면 쓸 수 있는 키다. */
    private static boolean standardDataKeyWorks(String baseUrl, String keyParam) {
        try {
            URI uri = new URI(baseUrl + "?serviceKey=" + keyParam + "&pageNo=1&numOfRows=1&type=json");
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(20_000);
            int status = connection.getResponseCode();
            connection.disconnect();
            return status == 200;
        } catch (Exception e) {
            return false;
        }
    }

    /** 이미 인코딩된 키(% 포함)를 또 인코딩하면 포털이 403 을 준다 — 다른 수집과 같은 규칙이다. */
    private static String serviceKeyParamOf(String key) {
        if (key == null || key.isEmpty()) return "";
        return key.contains("%") ? key : URLEncoder.encode(key, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * 표준데이터 응답 → 목록(학교·공원이 함께 쓴다).
     *
     * <p><b>목록이 어느 키 아래 오는지를 못 박지 않는다.</b> 공공데이터포털은 서비스마다
     * `response.body.items` · `result` · `data` 로 제각각이고 개편 때 바뀌기도 한다 —
     * 눈에 보이는 순서대로 찾아 들어간다. 못 찾으면 본문 앞부분을 로그에 남겨
     * (키·주소가 아니라 <b>구조</b>를 보고) 고칠 수 있게 한다.
     *
     * @param label 로그에 찍을 데이터 이름("학교" · "공원")
     */
    private static List<Map<String, Object>> standardDataToList(StringBuilder urlBuilder, String label) {
        try {
            URI uri = new URI(urlBuilder.toString());
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(60_000);      // 타임아웃을 두지 않으면 응답이 없을 때 영영 멈춘다
            connection.connect();

            /*
              **실패하면 사유를 남긴다.** 미신청 · 키 오류 · 한도 초과가 모두 다른 메시지인데,
              예외 이름만 찍으면 어느 것인지 알 수 없어 "왜 0건인지" 를 못 찾는다.
              주소와 키는 **절대 찍지 않는다**(이 저장소는 public 이다).
            */
            int status = connection.getResponseCode();
            if (status >= 400) {
                String reason = readAll(connection.getErrorStream());
                log.error("{} 수집 실패: HTTP {} · 서버가 보낸 사유: {}", label, status,
                        reason.isEmpty() ? "(본문 없음 — 활용신청 전이거나 주소가 다를 때 이렇다)"
                                         : reason.substring(0, Math.min(200, reason.length())));
                return Collections.emptyList();
            }

            StringBuilder sb = new StringBuilder(readAll(connection.getInputStream()));

            Map<String, Object> root = new ObjectMapper()
                    .readValue(sb.toString(), new TypeReference<Map<String, Object>>() {});

            List<Map<String, Object>> items = digStandardItems(root);
            if (items == null) {
                log.warn("{} 응답에서 목록을 찾지 못했습니다. 최상위 키: {}", label, root.keySet());
                return Collections.emptyList();
            }
            return items;
        } catch (Exception e) {
            log.error("{} 수집 실패: {}", label, e.getClass().getSimpleName());
            return Collections.emptyList();
        }
    }

    /** 응답 본문을 통째로 읽는다(스트림이 없으면 빈 문자열). */
    private static String readAll(java.io.InputStream stream) {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
        } catch (Exception ignored) {
            // 사유를 읽다 실패해도 수집 흐름을 막지 않는다
        }
        return sb.toString();
    }

    /** 응답 구조를 따라 들어가며 목록을 찾는다(response.body.items / result / data / items). */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> digStandardItems(Map<String, Object> root) {
        Object node = root;
        for (String key : new String[]{"response", "body"}) {
            if (node instanceof Map<?, ?> map && map.get(key) != null) node = map.get(key);
        }
        if (node instanceof Map<?, ?> map) {
            for (String key : new String[]{"items", "item", "result", "data"}) {
                Object value = map.get(key);
                if (value instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof Map) {
                    return (List<Map<String, Object>>) value;
                }
                // items: { item: [...] } 처럼 한 겹 더 싸인 경우
                if (value instanceof Map<?, ?> inner && inner.get("item") instanceof List<?> list2
                        && !list2.isEmpty() && list2.get(0) instanceof Map) {
                    return (List<Map<String, Object>>) list2;
                }
            }
        }
        return null;
    }

    /**
     * 공공데이터포털에서 재정경제부_공공기관 시설정보 자료 데이터를 DB에 저장하는 기능
     * 대상 데이터 : 공공기관 시설정보
     * 업데이트 시간 : 매일 08시 00분
     */
    @RequestMapping("/apis/fclt/list")
    //@Scheduled(cron = "0 0 08 * * *")
    public void fcltList() throws Exception {
        final int requestPerPage = 1000; // API 최대 요청 제한 건수
        final String base = "https://apis.data.go.kr/1051000/fclt/list";

        List<Map<String, Object>> allFcltItems = new ArrayList<>(); // 전체 데이터를 담을 리스트
        int pageNo = 1;

        while (true) {
            StringBuilder fcltList = new StringBuilder(base)
                    .append("?serviceKey=").append(apisServiceKey)
                    .append("&pageNo=").append(pageNo)
                    .append("&numOfRows=").append(requestPerPage)
                    .append("&resultType=").append("json");
            // 페이지별 데이터 조회
            List<Map<String, Object>> fcltItems = fcltInfoToList(fcltList);
            // 가져온 데이터가 없거나 비어있으면 반복 종료
            if (fcltItems == null || fcltItems.isEmpty()) { break; }
            // 전체 리스트에 누적
            allFcltItems.addAll(fcltItems);
            // 요청한 최대 건수(1000건)보다 적게 들어왔다면 마지막 페이지이므로 종료
            if (fcltItems.size() < requestPerPage) { break; }
            // 다음 페이지로 이동
            pageNo++;
        }
        // 최종적으로 전체 데이터(allCityItems)를 활용하는 로직 구현
        log.info("총 수집된 데이터 건수: " + allFcltItems.size());

        if (!allFcltItems.isEmpty()) {
            apisDataService.insertFcltInfo(allFcltItems);
            allFcltItems.clear();
        }

    }

    private static List<Map<String, Object>> fcltInfoToList(StringBuilder urlBuilder) {
        List<Map<String, Object>> resultData = new ArrayList<>();
        try {
            System.out.println("Request URL: " + urlBuilder.toString());

            URI uri = new URI(urlBuilder.toString());
            URL url = uri.toURL();

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.connect();

            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));

            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }

            // JSON 파싱
            Map<String, Object> listMap = new ObjectMapper().readValue(sb.toString(), new TypeReference<Map<String, Object>>() {});

            // 실제 JSON 구조("result")에 맞춰 데이터 추출
            if (listMap.containsKey("result") && listMap.get("result") != null) {
                resultData = (List<Map<String, Object>>) listMap.get("result");
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
        return resultData;
    }

    private static List<Map<String, Object>> busRouteInfoToList(StringBuilder urlBuilder) {
        List<Map<String, Object>> resultData = new ArrayList<>();
        try {
            System.out.println("Request URL: " + urlBuilder.toString());

            URI uri = new URI(urlBuilder.toString());
            URL url = uri.toURL();

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.connect();

            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));

            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            Map<String, Object> listMap = new ObjectMapper().readValue(sb.toString(), new TypeReference<>() {});
            Map<String, Object> apisData = (Map<String, Object>) listMap.get("response");
            Map<String, Object> body = (Map<String, Object>) apisData.get("body");

            Map<String, Object> items = (Map<String, Object>) body.get("items");
            resultData = (List<Map<String, Object>>) items.get("item");
        } catch (Exception e){
            e.printStackTrace();
        }
        return resultData;
    }
    private static Map<String, Object> busStopLocationToList(StringBuilder urlBuilder){
        Map<String, Object> resultData = new HashMap<>();
        try{
            System.out.println("Request URL: " + urlBuilder.toString());

            URI uri = new URI(urlBuilder.toString());
            URL url = uri.toURL();

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.connect();

            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));

            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            resultData = new ObjectMapper().readValue(sb.toString(), new TypeReference<Map<String, Object>>() {});
        } catch (Exception e){
            e.printStackTrace();
        }
        return resultData;
    }

    private static int toInt(Object o) {
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception ignore) { return 0; }
    }
    @SuppressWarnings("unchecked")
    private static int getDataSize(Map<String, Object> page) {
        Object data = page.get("data");
        if (data instanceof List) return ((List<?>) data).size();
        return 0;
    }



}
