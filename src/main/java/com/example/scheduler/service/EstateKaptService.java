package com.example.scheduler.service;

import com.example.scheduler.mapper.EstateKaptMapper;
import com.example.scheduler.util.DataTypeUtil;
import com.example.scheduler.util.KaptMatcher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 공동주택 단지 기본 정보(K-apt) 수집(2026-12-28 사용자 요청: "B1 진행해줘").
 *
 * <p>실거래 자료에 없는 <b>세대수 · 동수 · 주차 · 난방 · 시공사</b>를 국토교통부 두 API 에서 받아
 * {@code estate.apt_kapt} 에 담고, 실거래 단지({@code apt_seq})에 맞춰 붙인다.
 * <ol>
 *   <li>{@link #syncList()} 단지 목록(전체 목록 API, 1천 건씩) — 단지코드 · 이름 · 법정동코드</li>
 *   <li>{@link #fetchBasis(int, String)} 기본 정보(단지마다 1번) — 세대수 · 동수 · 주소 · 난방 · 시공사</li>
 *   <li>{@link #fetchDetail(int, String)} 상세 정보(단지마다 1번) — 주차 · 승강기 · CCTV · 충전기</li>
 *   <li>{@link #match(String, boolean)} 실거래 단지와 맞추기({@link KaptMatcher})</li>
 * </ol>
 *
 * <p>지킬 것(학교 · 공원 · 단지 좌표 수집에서 겪은 일)
 * <ul>
 *   <li><b>항목 이름을 짐작한 채로 믿지 않는다.</b> 포털이 영문 항목 이름을 글로 주지 않아(2026-12-28 확인)
 *       알려진 이름을 후보로 두고 대소문자를 가리지 않고 찾는다({@code DataTypeUtil.any}). 첫 응답의 항목
 *       이름을 한 번 로그에 찍고, 세대수 · 이름을 하나도 못 읽으면 ERROR 로 실제 이름을 찍는다.</li>
 *   <li><b>한도 · 미신청을 빈 결과로 넘기지 않는다.</b> 그 자리에서 멈추고 {@code stopped} 로 알린다 —
 *       "EMPTY" 로 적으면 그 단지는 다시 받지 않게 된다.</li>
 *   <li>연결 10초 · 읽기 30초 타임아웃, 429 · 5xx 는 2 → 8 → 18초 기다려 다시.</li>
 *   <li>로그 · DB 에 <b>키와 요청 주소를 남기지 않는다</b>(이 저장소는 public).</li>
 * </ul>
 */
@Service
public class EstateKaptService {

    private static final Logger log = LoggerFactory.getLogger(EstateKaptService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final XmlMapper XML = new XmlMapper();
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int LIST_ROWS = 1000;

    private final EstateKaptMapper mapper;
    private final String primaryKey;
    private final String backupKey;
    private final String listUrl;
    private final String basisUrl;
    private final String detailUrl;
    private final long delayMs;

    /** 한 번에 하나만 돈다 — 두 배치가 같은 단지를 동시에 받으면 한도만 두 배로 쓴다. */
    private final AtomicBoolean running = new AtomicBoolean(false);
    /** 첫 응답의 항목 이름을 한 번만 찍는다. */
    private final Set<String> loggedKeys = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public EstateKaptService(
            EstateKaptMapper mapper,
            @Value("${apikey.apis:}") String primaryKey,
            @Value("${apikey.apis2:}") String backupKey,
            @Value("${kapt.api.list-url:https://apis.data.go.kr/1613000/AptListService4/getTotalAptList4}") String listUrl,
            @Value("${kapt.api.basis-url:https://apis.data.go.kr/1613000/AptBasisInfoServiceV6/getAphusBassInfoV6}") String basisUrl,
            @Value("${kapt.api.detail-url:https://apis.data.go.kr/1613000/AptBasisInfoServiceV6/getAphusDtlInfoV6}") String detailUrl,
            @Value("${kapt.api.delay-ms:150}") long delayMs) {
        this.mapper = mapper;
        this.primaryKey = primaryKey;
        this.backupKey = backupKey;
        this.listUrl = listUrl;
        this.basisUrl = basisUrl;
        this.detailUrl = detailUrl;
        this.delayMs = delayMs;
    }

    // ── 1. 단지 목록 ─────────────────────────────────────────────────────────

    public Map<String, Object> syncList() {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!begin(out)) return out;
        try {
            String key = pickKey(listUrl + "?pageNo=1&numOfRows=1", out);
            if (key == null) return out;
            int page = 1;
            int received = 0;
            int inserted = 0;
            Integer total = null;
            while (true) {
                Reply r = call(listUrl + "?pageNo=" + page + "&numOfRows=" + LIST_ROWS, key);
                if (!r.ok()) {
                    stop(out, r, "목록 " + page + "쪽");
                    break;
                }
                if (total == null) total = r.totalCount;
                logKeysOnce("목록", r.items);
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map<String, Object> m : r.items) {
                    Map<String, Object> row = listRow(m);
                    if (row != null) rows.add(row);
                }
                warnIfNothingMapped("목록", r.items, rows.size());
                for (List<Map<String, Object>> chunk : DataTypeUtil.chunk(rows, 500)) {
                    for (Boolean isNew : mapper.upsertKaptList(chunk)) {
                        if (Boolean.TRUE.equals(isNew)) inserted++;
                    }
                }
                received += r.items.size();
                if (r.items.size() < LIST_ROWS || (total != null && received >= total)) break;
                page++;
                sleep();
            }
            out.put("totalCount", total);
            out.put("received", received);
            out.put("inserted", inserted);
            return out;
        } finally {
            running.set(false);
        }
    }

    /** 목록 한 줄 → 표 한 줄. 단지코드가 없으면 버린다. */
    static Map<String, Object> listRow(Map<String, Object> m) {
        String code = str(DataTypeUtil.any(m, "kaptCode", "KAPT_CODE"));
        if (code == null) return null;
        String bjd = digits(str(DataTypeUtil.any(m, "bjdCode", "BJD_CODE")));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kaptCode", code);
        row.put("kaptName", str(DataTypeUtil.any(m, "kaptName", "KAPT_NAME")));
        row.put("bjdCode", bjd);
        row.put("sggCd", bjd != null && bjd.length() >= 5 ? bjd.substring(0, 5) : null);
        row.put("umdCd", bjd != null && bjd.length() >= 10 ? bjd.substring(5, 10) : null);
        row.put("asSido", str(DataTypeUtil.any(m, "as1")));
        row.put("asSgg", str(DataTypeUtil.any(m, "as2")));
        row.put("asUmd", str(DataTypeUtil.any(m, "as3")));
        row.put("asRi", str(DataTypeUtil.any(m, "as4")));
        return row;
    }

    // ── 2. 기본 정보 ─────────────────────────────────────────────────────────

    public Map<String, Object> fetchBasis(int limit, String sggCd) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!begin(out)) return out;
        try {
            List<String> codes = mapper.selectKaptForBasis(limit, sggCd);
            out.put("target", codes.size());
            if (codes.isEmpty()) return out;
            String key = pickKey(basisUrl + "?kaptCode=" + codes.get(0), out);
            if (key == null) return out;
            int ok = 0, empty = 0, failed = 0;
            for (String code : codes) {
                Reply r = call(basisUrl + "?kaptCode=" + enc(code), key);
                if (r.blocked()) {
                    stop(out, r, "기본 정보 " + code);
                    break;
                }
                if (!r.ok()) {
                    mapper.markKaptBasis(code, "FAILED", r.reason());
                    failed++;
                } else if (r.items.isEmpty()) {
                    mapper.markKaptBasis(code, "EMPTY", null);
                    empty++;
                } else {
                    logKeysOnce("기본 정보", r.items);
                    Map<String, Object> row = basisRow(code, r.items.get(0));
                    if (ok == 0 && row.get("households") == null && row.get("kaptAddr") == null) {
                        log.error("K-apt 기본 정보: 세대수 · 주소를 하나도 못 읽었습니다. 실제 항목 이름: {}",
                                r.items.get(0).keySet());
                    }
                    mapper.updateKaptBasis(row);
                    ok++;
                }
                sleep();
            }
            out.put("ok", ok);
            out.put("empty", empty);
            out.put("failed", failed);
            return out;
        } finally {
            running.set(false);
        }
    }

    /** 기본 정보 응답 한 건 → 표 칸. 이름 후보는 알려진 꼴과 밑줄 꼴을 함께 둔다. */
    static Map<String, Object> basisRow(String code, Map<String, Object> m) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kaptCode", code);
        row.put("kaptName", str(DataTypeUtil.any(m, "kaptName")));
        String bjd = digits(str(DataTypeUtil.any(m, "bjdCode")));
        row.put("bjdCode", bjd);
        row.put("sggCd", bjd != null && bjd.length() >= 5 ? bjd.substring(0, 5) : null);
        row.put("umdCd", bjd != null && bjd.length() >= 10 ? bjd.substring(5, 10) : null);
        String addr = str(DataTypeUtil.any(m, "kaptAddr"));
        String road = str(DataTypeUtil.any(m, "doroJuso"));
        row.put("kaptAddr", cut(addr, 300));
        row.put("doroJuso", cut(road, 300));
        Object[] lot = KaptMatcher.parseLot(addr);
        row.put("jibunSan", lot == null ? null : lot[0]);
        row.put("jibunBonbun", lot == null ? null : lot[1]);
        row.put("jibunBubun", lot == null ? null : lot[2]);
        Object[] rd = KaptMatcher.parseRoad(road);
        row.put("roadNm", rd == null ? null : cut((String) rd[0], 80));
        row.put("roadBonbun", rd == null ? null : rd[1]);
        row.put("roadBubun", null);
        row.put("households", num(DataTypeUtil.any(m, "kaptdaCnt", "kaptDaCnt")));
        row.put("dongCnt", num(DataTypeUtil.any(m, "kaptDongCnt")));
        row.put("hoCnt", num(DataTypeUtil.any(m, "hoCnt")));
        row.put("topFloor", num(DataTypeUtil.any(m, "kaptTopFloor")));
        row.put("baseFloor", num(DataTypeUtil.any(m, "kaptBaseFloor")));
        String use = digits(str(DataTypeUtil.any(m, "kaptUsedate", "kaptUseDate")));
        row.put("useDate", use != null && use.length() >= 8 ? use.substring(0, 8) : use);
        row.put("saleType", cut(str(DataTypeUtil.any(m, "codeSaleNm")), 40));
        row.put("heatType", cut(str(DataTypeUtil.any(m, "codeHeatNm")), 40));
        row.put("hallType", cut(str(DataTypeUtil.any(m, "codeHallNm")), 40));
        row.put("mgrType", cut(str(DataTypeUtil.any(m, "codeMgrNm")), 40));
        row.put("aptType", cut(str(DataTypeUtil.any(m, "codeAptNm")), 40));
        row.put("builder", cut(str(DataTypeUtil.any(m, "kaptBcompany")), 150));
        row.put("developer", cut(str(DataTypeUtil.any(m, "kaptAcompany")), 150));
        row.put("totArea", DataTypeUtil.toDecimal(DataTypeUtil.any(m, "kaptTarea")));
        row.put("mgmtArea", DataTypeUtil.toDecimal(DataTypeUtil.any(m, "kaptMarea")));
        row.put("privArea", DataTypeUtil.toDecimal(DataTypeUtil.any(m, "privArea")));
        row.put("hh60", num(DataTypeUtil.any(m, "kaptMparea60", "kaptMparea_60")));
        row.put("hh85", num(DataTypeUtil.any(m, "kaptMparea85", "kaptMparea_85")));
        row.put("hh135", num(DataTypeUtil.any(m, "kaptMparea135", "kaptMparea_135")));
        row.put("hh136", num(DataTypeUtil.any(m, "kaptMparea136", "kaptMparea_136")));
        row.put("rawBasis", rawOf(m));
        return row;
    }

    // ── 3. 상세 정보 ─────────────────────────────────────────────────────────

    public Map<String, Object> fetchDetail(int limit, String sggCd) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!begin(out)) return out;
        try {
            List<String> codes = mapper.selectKaptForDetail(limit, sggCd);
            out.put("target", codes.size());
            if (codes.isEmpty()) return out;
            String key = pickKey(detailUrl + "?kaptCode=" + codes.get(0), out);
            if (key == null) return out;
            int ok = 0, empty = 0, failed = 0;
            for (String code : codes) {
                Reply r = call(detailUrl + "?kaptCode=" + enc(code), key);
                if (r.blocked()) {
                    stop(out, r, "상세 정보 " + code);
                    break;
                }
                if (!r.ok()) {
                    mapper.markKaptDetail(code, "FAILED", r.reason());
                    failed++;
                } else if (r.items.isEmpty()) {
                    mapper.markKaptDetail(code, "EMPTY", null);
                    empty++;
                } else {
                    logKeysOnce("상세 정보", r.items);
                    Map<String, Object> row = detailRow(code, r.items.get(0));
                    if (ok == 0 && row.get("parkingGround") == null && row.get("parkingUnder") == null
                            && row.get("elevatorCnt") == null) {
                        log.error("K-apt 상세 정보: 주차 · 승강기를 하나도 못 읽었습니다. 실제 항목 이름: {}",
                                r.items.get(0).keySet());
                    }
                    mapper.updateKaptDetail(row);
                    ok++;
                }
                sleep();
            }
            out.put("ok", ok);
            out.put("empty", empty);
            out.put("failed", failed);
            return out;
        } finally {
            running.set(false);
        }
    }

    static Map<String, Object> detailRow(String code, Map<String, Object> m) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kaptCode", code);
        row.put("parkingGround", num(DataTypeUtil.any(m, "kaptdPcnt")));
        row.put("parkingUnder", num(DataTypeUtil.any(m, "kaptdPcntu")));
        row.put("elevatorCnt", num(DataTypeUtil.any(m, "kaptdEcnt")));
        row.put("cctvCnt", num(DataTypeUtil.any(m, "kaptdCccnt")));
        row.put("evChargerGround", num(DataTypeUtil.any(m, "groundElChargerCnt")));
        row.put("evChargerUnder", num(DataTypeUtil.any(m, "undergroundElChargerCnt")));
        row.put("structure", cut(str(DataTypeUtil.any(m, "codeStr")), 60));
        row.put("subwayLine", cut(str(DataTypeUtil.any(m, "subwayLine")), 100));
        row.put("subwayStation", cut(str(DataTypeUtil.any(m, "subwayStation")), 100));
        row.put("subwayWalk", cut(str(DataTypeUtil.any(m, "kaptdWtimesub")), 40));
        row.put("busWalk", cut(str(DataTypeUtil.any(m, "kaptdWtimebus")), 40));
        row.put("welfareFacility", cut(str(DataTypeUtil.any(m, "welfareFacility")), 500));
        row.put("convenientFacility", cut(str(DataTypeUtil.any(m, "convenientFacility")), 500));
        row.put("educationFacility", cut(str(DataTypeUtil.any(m, "educationFacility")), 500));
        row.put("rawDetail", rawOf(m));
        return row;
    }

    // ── 4. 실거래 단지와 맞추기 ──────────────────────────────────────────────

    /**
     * 시군구마다 K-apt 단지와 실거래 단지를 메모리에 올려 맞춘다(DB 는 읽기 두 번 · 고치기 n 번).
     * {@code onlyUnmatched} 면 아직 맞추지 않은 단지가 있는 시군구만 돈다.
     */
    public Map<String, Object> match(String sggCd, boolean onlyUnmatched) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!begin(out)) return out;
        try {
            List<String> sggs = sggCd != null && !sggCd.isBlank()
                    ? List.of(sggCd) : mapper.selectKaptSggList(onlyUnmatched);
            Map<String, Integer> byMethod = new LinkedHashMap<>();
            int total = 0;
            for (String sgg : sggs) {
                List<KaptMatcher.Kapt> kapts = new ArrayList<>();
                for (Map<String, Object> m : mapper.selectKaptForMatch(sgg)) kapts.add(kaptOf(m));
                List<KaptMatcher.Complex> pool = new ArrayList<>();
                for (Map<String, Object> m : mapper.selectComplexForMatch(sgg)) pool.add(complexOf(m));
                Map<String, KaptMatcher.Result> res = KaptMatcher.matchAll(kapts, pool);
                for (Map.Entry<String, KaptMatcher.Result> e : res.entrySet()) {
                    mapper.updateKaptMatch(e.getKey(), e.getValue().aptSeq, e.getValue().method);
                    byMethod.merge(e.getValue().method, 1, Integer::sum);
                    total++;
                }
            }
            out.put("sggCount", sggs.size());
            out.put("kapt", total);
            out.put("byMethod", byMethod);
            return out;
        } finally {
            running.set(false);
        }
    }

    public Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        if (mapper.existsKaptTable() == 0) {
            out.put("ready", false);
            out.put("reason", "NO_TABLE");
            return out;
        }
        out.put("ready", true);
        out.putAll(mapper.selectKaptStats());
        out.put("running", running.get());
        return out;
    }

    private static KaptMatcher.Kapt kaptOf(Map<String, Object> m) {
        KaptMatcher.Kapt k = new KaptMatcher.Kapt();
        k.kaptCode = str(m.get("kapt_code"));
        k.kaptName = str(m.get("kapt_name"));
        k.sggCd = str(m.get("sgg_cd"));
        k.umdCd = str(m.get("umd_cd"));
        k.umdNm = str(m.get("as_umd"));
        k.bonbun = num(m.get("jibun_bonbun"));
        k.bubun = num(m.get("jibun_bubun"));
        Object san = m.get("jibun_san");
        k.san = san == null ? null : Boolean.valueOf(String.valueOf(san));
        k.roadNm = str(m.get("road_nm"));
        k.roadBonbun = num(m.get("road_bonbun"));
        return k;
    }

    private static KaptMatcher.Complex complexOf(Map<String, Object> m) {
        KaptMatcher.Complex c = new KaptMatcher.Complex();
        c.aptSeq = str(m.get("apt_seq"));
        c.sggCd = str(m.get("sgg_cd"));
        c.umdCd = str(m.get("umd_cd"));
        c.umdNm = str(m.get("umd_nm"));
        c.aptNm = str(m.get("apt_nm"));
        c.bonbun = num(m.get("bonbun"));
        c.bubun = num(m.get("bubun"));
        c.san = "2".equals(str(m.get("land_cd")));
        c.roadNm = str(m.get("road_nm"));
        c.roadBonbun = num(m.get("road_bonbun"));
        Integer deals = num(m.get("deal_count"));
        c.dealCount = deals == null ? 0 : deals;
        return c;
    }

    // ── 호출 ─────────────────────────────────────────────────────────────────

    /** 응답 한 번. code 는 원천 결과 코드(정상 "00"/"000"), items 는 그 안의 항목들. */
    static final class Reply {
        int http;
        String code;
        String message;
        Integer totalCount;
        List<Map<String, Object>> items = new ArrayList<>();
        String error;

        boolean ok() {
            return error == null && http == 200 && (code == null || code.matches("0+") || "03".equals(code));
        }

        /** 계속 불러도 소용없는 상태 — 미신청 · 키 오류 · 한도. 단지를 FAILED 로 적지 않고 멈춘다. */
        boolean blocked() {
            if ("30".equals(code) || "31".equals(code) || "22".equals(code) || "20".equals(code)) return true;
            return http == 401 || http == 403 || http == 429;
        }

        String reason() {
            if (error != null) return cut(error, 200);
            String m = (code == null ? "HTTP " + http : code) + (message == null ? "" : " " + message);
            return cut(m, 200);
        }
    }

    /** 두 키 중 이 API 에 쓸 수 있는 것을 고른다. 둘 다 안 되면 out 에 사유를 적고 null. */
    private String pickKey(String probeUrl, Map<String, Object> out) {
        String[] keys = {primaryKey, backupKey};
        Reply last = null;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] == null || keys[i].isBlank()) continue;
            String param = keyParam(keys[i]);
            Reply r = call(probeUrl, param);
            if (!r.blocked() && r.error == null) {
                log.info("K-apt 수집: 서비스 키 {}번을 씁니다", i + 1);
                return param;
            }
            log.warn("K-apt 수집: 서비스 키 {}번은 쓸 수 없습니다({})", i + 1, r.reason());
            last = r;
        }
        stop(out, last, "키 고르기");
        return null;
    }

    /**
     * 키는 이미 URL 인코딩된 꼴로 들어온다 — 한 번 더 인코딩하면 403(2026-10-06 사고).
     * 규칙은 {@code ApisDataSchedulerController.serviceKeyParamOf} 와 같다.
     */
    private static String keyParam(String key) {
        return key.contains("%") ? key : URLEncoder.encode(key, StandardCharsets.UTF_8);
    }

    private Reply call(String url, String keyParam) {
        String full = url + (url.contains("?") ? "&" : "?") + "serviceKey=" + keyParam;
        int[] waits = {2_000, 8_000, 18_000};
        Reply r = null;
        for (int attempt = 0; attempt <= waits.length; attempt++) {
            r = callOnce(full);
            // "04 HTTP_ERROR" 는 포털 관문이 원천에 못 닿았다는 뜻이다. 같은 단지도 다시 부르면 된다
            // (2026-12-28 활용신청 직후 1초 간격 10번 중 8번이 04 · 2번이 정상).
            boolean retry = r.http == 429 || r.http >= 500 || (r.error != null && r.http == 0)
                    || "04".equals(r.code);
            if (!retry || attempt == waits.length) break;
            try {
                Thread.sleep(waits[attempt]);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return r;
    }

    private Reply callOnce(String fullUrl) {
        Reply r = new Reply();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(fullUrl).toURL().openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            r.http = conn.getResponseCode();
            InputStream in = r.http >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = in == null ? "" : read(in);
            parse(body, r);
        } catch (Exception e) {
            // 주소에 키가 들어 있어 예외 메시지를 그대로 남기지 않는다 — 종류만
            r.error = e.getClass().getSimpleName();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return r;
    }

    /** JSON · XML 둘 다 받는다. 포털 관문의 오류(OpenAPI_ServiceResponse)도 같은 꼴로 옮긴다. */
    static void parse(String body, Reply r) {
        if (body == null || body.isBlank()) return;
        JsonNode root;
        try {
            String t = body.trim();
            root = t.startsWith("<") ? XML.readTree(t) : JSON.readTree(t);
        } catch (Exception e) {
            r.error = "PARSE " + e.getClass().getSimpleName();
            return;
        }
        JsonNode gate = find(root, "cmmMsgHeader");
        if (gate != null) {
            r.code = text(gate.get("returnReasonCode"));
            r.message = text(gate.get("errMsg"));
            return;
        }
        JsonNode header = find(root, "header");
        if (header != null) {
            r.code = text(header.get("resultCode"));
            r.message = text(header.get("resultMsg"));
        }
        JsonNode body2 = find(root, "body");
        JsonNode base = body2 == null ? root : body2;
        Integer total = num(text(base.get("totalCount")));
        r.totalCount = total;
        JsonNode items = base.get("items");
        if (items != null && items.isObject() && items.has("item")) items = items.get("item");
        if (items == null) items = base.get("item");
        if (items == null) return;
        if (items.isArray()) {
            for (JsonNode n : items) if (n.isObject()) r.items.add(toMap(n));
        } else if (items.isObject() && items.size() > 0) {
            r.items.add(toMap(items));
        }
    }

    private static JsonNode find(JsonNode n, String name) {
        if (n == null) return null;
        if (n.has(name)) return n.get(name);
        Iterator<JsonNode> it = n.elements();
        while (it.hasNext()) {
            JsonNode child = it.next();
            if (child.isContainerNode()) {
                JsonNode f = find(child, name);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static Map<String, Object> toMap(JsonNode n) {
        Map<String, Object> m = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> it = n.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> e = it.next();
            JsonNode v = e.getValue();
            m.put(e.getKey(), v == null || v.isNull() ? null : (v.isValueNode() ? v.asText() : v.toString()));
        }
        return m;
    }

    // ── 작은 도우미 ──────────────────────────────────────────────────────────

    private boolean begin(Map<String, Object> out) {
        if (mapper.existsKaptTable() == 0) {
            out.put("ready", false);
            out.put("reason", "NO_TABLE");
            out.put("message", "estate.apt_kapt 표가 없습니다. sj-lab/db/estate/estate_apt_kapt.sql 을 먼저 실행하세요.");
            return false;
        }
        if (!running.compareAndSet(false, true)) {
            out.put("ready", true);
            out.put("reason", "BUSY");
            out.put("message", "다른 K-apt 수집이 도는 중입니다.");
            return false;
        }
        out.put("ready", true);
        return true;
    }

    private static void stop(Map<String, Object> out, Reply r, String where) {
        out.put("stopped", true);
        out.put("stoppedAt", where);
        String reason = r == null ? "키 없음" : r.reason();
        out.put("stopReason", reason);
        if (r != null && ("30".equals(r.code) || r.http == 403)) {
            out.put("hint", "공공데이터포털에서 이 서비스에 활용신청이 필요합니다(키마다 따로).");
        } else if (r != null && ("22".equals(r.code) || r.http == 429)) {
            out.put("hint", "오늘 한도를 다 썼습니다. 내일 다시 부르세요.");
        }
        log.warn("K-apt 수집 멈춤({}): {}", where, reason);
    }

    private void logKeysOnce(String label, List<Map<String, Object>> items) {
        if (items.isEmpty() || !loggedKeys.add(label)) return;
        log.info("K-apt {} 응답 항목 이름: {}", label, items.get(0).keySet());
    }

    private static void warnIfNothingMapped(String label, List<Map<String, Object>> items, int mapped) {
        if (!items.isEmpty() && mapped == 0) {
            log.error("K-apt {}: 단지코드를 하나도 못 읽었습니다. 실제 항목 이름: {}", label, items.get(0).keySet());
        }
    }

    private void sleep() {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String read(InputStream in) throws java.io.IOException {
        try (in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            in.transferTo(bo);
            return bo.toString(StandardCharsets.UTF_8);
        }
    }

    private static String rawOf(Map<String, Object> m) {
        try {
            return JSON.writeValueAsString(m);
        } catch (Exception e) {
            return null;
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String text(JsonNode n) {
        return n == null || n.isNull() ? null : n.asText();
    }

    static String str(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }

    /** "4424" · "4424.0" · "4,424" 모두 4424. 숫자가 아니면 null. */
    static Integer num(Object o) {
        String s = str(o);
        if (s == null) return null;
        s = s.replace(",", "");
        try {
            return (int) Math.round(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String digits(String s) {
        if (s == null) return null;
        String d = s.replaceAll("[^0-9]", "");
        return d.isEmpty() ? null : d;
    }

    static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
