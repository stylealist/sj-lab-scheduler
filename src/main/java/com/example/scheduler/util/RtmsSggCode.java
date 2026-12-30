package com.example.scheduler.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 국토교통부 실거래 API(RTMS)의 시군구 코드 짝.
 *
 * <p>2026-12-29 확인: 원천이 광주광역시 · 전라남도 거래를 지난 거래까지 모두 새 코드 {@code 12xxx}
 * ("전남광주통합특별시")로 바꿨다. 옛 코드({@code 29xxx} · {@code 46xxx})로 물으면 늘 0건이고,
 * 새 코드로 물어야 나온다(2020-01 ~ 2026-12 어느 달이나 같았다).
 *
 * <p>그런데 응답의 단지 키 {@code aptSeq} 는 옛 코드 그대로다({@code 29170-723}). 지도 경계
 * ({@code public.g_sgg}) · 지역 이름 · 단지 좌표({@code estate.apt_complex})도 모두 옛 코드라,
 * <b>묻기는 새 코드로 하고 저장은 옛 코드로</b> 한다. 그래야 화면 쪽을 하나도 고치지 않는다.
 *
 * <p>짝은 원천에 새 코드 {@code 12100 ~ 12995} 를 5 간격으로 물어 응답의 {@code aptSeq} 앞자리로
 * 맞췄다(27곳 모두 하나씩 짝이 있었다). 원천이 다시 바꾸면 이 표만 고친다.
 */
public final class RtmsSggCode {

    /** 옛 코드 → 원천이 지금 쓰는 새 코드. */
    private static final Map<String, String> OLD_TO_NEW;
    /** 새 코드 → 옛 코드. */
    private static final Map<String, String> NEW_TO_OLD;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        // 광주광역시
        m.put("29110", "12210"); // 동구
        m.put("29140", "12240"); // 서구
        m.put("29155", "12270"); // 남구
        m.put("29170", "12300"); // 북구
        m.put("29200", "12330"); // 광산구
        // 전라남도
        m.put("46110", "12110"); // 목포시
        m.put("46130", "12130"); // 여수시
        m.put("46150", "12150"); // 순천시
        m.put("46170", "12170"); // 나주시
        m.put("46230", "12190"); // 광양시
        m.put("46710", "12710"); // 담양군
        m.put("46720", "12720"); // 곡성군
        m.put("46730", "12730"); // 구례군
        m.put("46770", "12740"); // 고흥군
        m.put("46780", "12750"); // 보성군
        m.put("46790", "12760"); // 화순군
        m.put("46800", "12770"); // 장흥군
        m.put("46810", "12780"); // 강진군
        m.put("46820", "12790"); // 해남군
        m.put("46830", "12800"); // 영암군
        m.put("46840", "12810"); // 무안군
        m.put("46860", "12820"); // 함평군
        m.put("46870", "12830"); // 영광군
        m.put("46880", "12840"); // 장성군
        m.put("46890", "12850"); // 완도군
        m.put("46900", "12860"); // 진도군
        m.put("46910", "12870"); // 신안군
        OLD_TO_NEW = Collections.unmodifiableMap(m);

        Map<String, String> r = new HashMap<>();
        m.forEach((oldCd, newCd) -> r.put(newCd, oldCd));
        NEW_TO_OLD = Collections.unmodifiableMap(r);
    }

    private RtmsSggCode() {
    }

    /** 원천에 물을 때 쓰는 코드. 바뀌지 않은 지역은 그대로 돌려준다. */
    public static String queryCode(String storedCd) {
        if (storedCd == null) return null;
        return OLD_TO_NEW.getOrDefault(storedCd, storedCd);
    }

    /** 저장할 코드. 원천이 준 새 코드를 옛 코드로 되돌린다. 바뀌지 않은 지역은 그대로다. */
    public static String storedCode(String sourceCd) {
        if (sourceCd == null) return null;
        return NEW_TO_OLD.getOrDefault(sourceCd.trim(), sourceCd);
    }

    /** 짝이 있는(원천이 코드를 바꾼) 지역인가. */
    public static boolean isRemapped(String storedCd) {
        return storedCd != null && OLD_TO_NEW.containsKey(storedCd);
    }

    /**
     * 앞 5자리가 시군구인 번호(법정동 10자리 · 필지 번호 PNU 19자리)를 <b>새 코드</b>로 바꾼다.
     *
     * <p>2026-12-30 확인: 주소 · 지도 API 도 광주 · 전남을 새 코드로 바꿨다 — 행안부 좌표제공의
     * {@code admCd} · {@code rnMgtSn}, 브이월드 연속지적도의 {@code pnu}, 브이월드 지오코더의
     * {@code level4LC}, 카카오 {@code b_code} 가 모두 {@code 12210…} 이다. 옛 코드로 물으면 0건이다.
     */
    public static String toNewPrefix(String code) {
        if (code == null || code.length() < 5) return code;
        String n = OLD_TO_NEW.get(code.substring(0, 5));
        return n == null ? code : n + code.substring(5);
    }

    /**
     * 앞 5자리를 <b>옛 코드</b>로 바꾼다. 건물관리번호({@code bdMgtSn} · 브이월드 건물의
     * {@code bd_mgt_sn})는 새 코드로 바뀌지 않아(2026-12-30 확인: {@code 29110…}) 건물을
     * 찾거나 견줄 때는 이쪽을 쓴다.
     */
    public static String toOldPrefix(String code) {
        if (code == null || code.length() < 5) return code;
        String o = NEW_TO_OLD.get(code.substring(0, 5));
        return o == null ? code : o + code.substring(5);
    }

    /** 짝 표의 크기(시험용). */
    public static int size() {
        return OLD_TO_NEW.size();
    }

    /**
     * 받은 거래들의 {@code sggCd} 를 옛 코드로 되돌린다. 단지 키({@code aptSeq})와 도로명 코드
     * ({@code roadNmSggCd})는 원천 값 그대로 둔다 — 단지 키는 이미 옛 코드이고, 도로명 코드는
     * 주소 찾기(좌표)에 원천 값 그대로 쓰는 것이 맞다.
     *
     * @return 바꾼 건수
     */
    public static int restoreStoredCodes(List<Map<String, Object>> items) {
        if (items == null) return 0;
        int changed = 0;
        for (Map<String, Object> item : items) {
            if (item == null) continue;
            Object v = item.get("sggCd");
            if (v == null) continue;
            String src = String.valueOf(v).trim();
            String old = NEW_TO_OLD.get(src);
            if (old != null) {
                item.put("sggCd", old);
                changed++;
            }
        }
        return changed;
    }
}
