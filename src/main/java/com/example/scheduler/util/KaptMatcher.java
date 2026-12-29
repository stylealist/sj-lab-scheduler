package com.example.scheduler.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * K-apt 단지(kaptCode)를 실거래 단지(apt_seq)에 맞춘다(2026-12-28).
 *
 * <p>두 자료는 키를 공유하지 않는다. K-apt 는 법정동코드 · 법정동 주소(지번 포함) · 도로명 주소 · 단지명을
 * 주고, 실거래 단지 표({@code estate.apt_complex})는 시군구 · 읍면동 코드 · 본번 · 부번 · 도로명 · 건물번호 ·
 * 이름을 가진다. 그래서 <b>믿을 만한 것부터</b> 차례로 본다.
 * <ol>
 *   <li>{@code JIBUN} — 같은 법정동 + 같은 본번 · 부번이 하나뿐이면 그것</li>
 *   <li>{@code JIBUN_NAME} — 같은 지번에 단지가 여럿이면(1단지 · 2단지 같은) 이름이 가장 닮은 것.
 *       이름이 전혀 닮지 않았으면 고르지 않고 다음 단계로 넘긴다(아무거나 고르면 남의 세대수가 붙는다)</li>
 *   <li>{@code ROAD} — 같은 시군구 + 같은 도로명 · 건물번호(같은 방식으로 여럿이면 이름)</li>
 *   <li>{@code NAME} — 같은 법정동 안에서 이름이 같거나 한쪽이 다른 쪽을 품을 때, 그런 단지가 하나뿐이면</li>
 * </ol>
 * 못 맞추면 {@code NONE}. DB 없이 시험할 수 있게 순수 자바로 둔다({@code KaptMatcherTest}).
 */
public final class KaptMatcher {

    private KaptMatcher() {}

    /** K-apt 쪽 한 단지(맞추기에 필요한 칸만). */
    public static final class Kapt {
        public String kaptCode;
        public String kaptName;
        public String sggCd;
        public String umdCd;
        public String umdNm;
        public Integer bonbun;
        public Integer bubun;
        public Boolean san;
        public String roadNm;
        public Integer roadBonbun;
    }

    /** 실거래 단지 쪽 한 단지. */
    public static final class Complex {
        public String aptSeq;
        public String sggCd;
        public String umdCd;
        public String umdNm;
        public Integer bonbun;
        public Integer bubun;
        public boolean san;
        public String roadNm;
        public Integer roadBonbun;
        public String aptNm;
        public int dealCount;
    }

    /** 맞춘 결과. aptSeq 가 null 이면 못 맞춘 것(method = NONE). */
    public static final class Result {
        public final String aptSeq;
        public final String method;

        Result(String aptSeq, String method) {
            this.aptSeq = aptSeq;
            this.method = method;
        }
    }

    // ── 주소 뜯기 ───────────────────────────────────────────────────────────

    private static final Pattern LOT = Pattern.compile("^(산)?(\\d{1,5})(?:-(\\d{1,5}))?$");
    private static final Pattern ROAD_NAME = Pattern.compile(".+(로|길)$");
    private static final Pattern BUILDING_NO = Pattern.compile("^(\\d{1,5})(?:-(\\d{1,5}))?$");

    /**
     * 법정동 주소에서 지번을 뽑는다 — {@code [산여부, 본번, 부번]}, 못 뽑으면 null.
     *
     * <p>"서울특별시 강남구 대치동 316 은마아파트" 처럼 읍면동(리) 다음에 지번이 온다. 앞 두 낱말(시도 ·
     * 시군구)은 건너뛰고 처음으로 지번 꼴인 낱말을 쓴다. "회현동1가" 같은 동 이름은 숫자로 끝나도 지번 꼴이
     * 아니라 걸리지 않는다. "산 12-3" 처럼 띄어 쓴 산도 받는다.
     */
    public static Object[] parseLot(String addr) {
        if (addr == null) return null;
        String[] t = addr.trim().replace(",", " ").split("\\s+");
        for (int i = 2; i < t.length; i++) {
            String w = t[i];
            if ("산".equals(w) && i + 1 < t.length) {
                w = "산" + t[i + 1];
            }
            Matcher m = LOT.matcher(w);
            if (m.matches()) {
                boolean san = m.group(1) != null;
                int bon = Integer.parseInt(m.group(2));
                int bu = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
                if (bon == 0) return null;
                return new Object[] {san, bon, bu};
            }
        }
        return null;
    }

    /**
     * 도로명 주소에서 도로명과 건물 본번을 뽑는다 — {@code [도로명, 본번]}, 못 뽑으면 null.
     * "경기도 수원시 영통구 광교중앙로 140 (하동, …)" → ["광교중앙로", 140].
     */
    public static Object[] parseRoad(String addr) {
        if (addr == null) return null;
        String[] t = addr.trim().replace(",", " ").replace("(", " (").split("\\s+");
        for (int i = 1; i + 1 < t.length; i++) {
            if (!ROAD_NAME.matcher(t[i]).matches()) continue;
            String next = t[i + 1];
            if ("지하".equals(next) && i + 2 < t.length) next = t[i + 2];
            Matcher m = BUILDING_NO.matcher(next);
            if (m.matches()) {
                return new Object[] {t[i], Integer.parseInt(m.group(1))};
            }
        }
        return null;
    }

    // ── 이름 ─────────────────────────────────────────────────────────────────

    /**
     * 비교용 이름. 띄어쓰기 · 괄호 안 · 문장부호 · "아파트" 를 뗀다.
     * "1단지" · "2차" 같은 숫자는 남긴다 — 그것으로 같은 지번의 단지를 가르기 때문이다.
     */
    public static String normalizeName(String name) {
        if (name == null) return "";
        String s = name.toLowerCase();
        s = s.replaceAll("\\([^)]*\\)", "");
        s = s.replaceAll("\\[[^\\]]*\\]", "");
        s = s.replace("아파트", "").replace("apt", "");
        s = s.replaceAll("[\\s·.,\\-_&'\"()\\[\\]]", "");
        return s;
    }

    /** 이름이 얼마나 닮았나. 3 같음 · 2 한쪽이 품음 · 1 앞 네 글자 같음 · 0 다름. */
    public static int nameScore(String a, String b) {
        String x = normalizeName(a);
        String y = normalizeName(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        if (x.equals(y)) return 3;
        if (x.length() >= 2 && y.length() >= 2 && (x.contains(y) || y.contains(x))) return 2;
        int n = 0;
        while (n < x.length() && n < y.length() && x.charAt(n) == y.charAt(n)) n++;
        return n >= 4 ? 1 : 0;
    }

    /** 비교용 이름 둘 중 짧은 쪽. */
    static String shorter(String a, String b) {
        String x = normalizeName(a);
        String y = normalizeName(b);
        return x.length() <= y.length() ? x : y;
    }

    /** 이름이 동 이름("대치" · "대치동")뿐인가. 동 이름을 모르면 false. */
    static boolean placeOnly(String normalized, String umdNm) {
        if (normalized == null || normalized.isEmpty() || umdNm == null) return false;
        String umd = normalizeName(umdNm);
        String base = umd.replaceAll("(동|리|읍|면|가)$", "");
        return normalized.equals(umd) || (!base.isEmpty() && normalized.equals(base));
    }

    // ── 맞추기 ───────────────────────────────────────────────────────────────

    /** 한 시군구 안의 K-apt 단지들을 그 시군구의 실거래 단지들에 맞춘다. */
    public static Map<String, Result> matchAll(List<Kapt> kapts, List<Complex> complexes) {
        Map<String, Result> out = new HashMap<>();
        for (Kapt k : kapts) {
            out.put(k.kaptCode, match(k, complexes));
        }
        return out;
    }

    public static Result match(Kapt k, List<Complex> complexes) {
        List<Complex> sameUmd = new ArrayList<>();
        for (Complex c : complexes) {
            if (!eq(c.sggCd, k.sggCd)) continue;
            if (sameUmd(c, k)) sameUmd.add(c);
        }

        // 1 · 2 — 지번
        if (k.bonbun != null) {
            List<Complex> lot = new ArrayList<>();
            int bu = k.bubun == null ? 0 : k.bubun;
            for (Complex c : sameUmd) {
                if (c.bonbun == null || c.bonbun.intValue() != k.bonbun) continue;
                if ((c.bubun == null ? 0 : c.bubun) != bu) continue;
                if (k.san != null && c.san != k.san) continue;
                lot.add(c);
            }
            if (lot.size() == 1) return new Result(lot.get(0).aptSeq, "JIBUN");
            if (lot.size() > 1) {
                Complex best = bestByName(k.kaptName, lot);
                if (best != null) return new Result(best.aptSeq, "JIBUN_NAME");
            }
        }

        // 3 — 도로명 · 건물번호
        if (k.roadNm != null && k.roadBonbun != null) {
            List<Complex> road = new ArrayList<>();
            for (Complex c : complexes) {
                if (!eq(c.sggCd, k.sggCd)) continue;
                if (c.roadBonbun == null || c.roadBonbun.intValue() != k.roadBonbun) continue;
                if (!k.roadNm.equals(c.roadNm)) continue;
                road.add(c);
            }
            if (road.size() == 1) return new Result(road.get(0).aptSeq, "ROAD");
            if (road.size() > 1) {
                Complex best = bestByName(k.kaptName, road);
                if (best != null) return new Result(best.aptSeq, "ROAD");
            }
        }

        // 4 — 같은 동 안 이름(같음 · 품음만. 앞 네 글자만 같은 것은 믿지 않는다)
        Complex only = null;
        int bestScore = 0;
        int ties = 0;
        for (Complex c : sameUmd) {
            int s = nameScore(k.kaptName, c.aptNm);
            if (s < 2) continue;
            // 품는 쪽 이름이 동 이름뿐이면 믿지 않는다 — 실거래 이름 "대치" 가 "대치선경" · "대치미도맨션"
            // 둘 다에 붙었다(2026-12-28 강남구 첫 수집에서 확인).
            if (s == 2 && placeOnly(shorter(k.kaptName, c.aptNm), k.umdNm != null ? k.umdNm : c.umdNm)) continue;
            if (s > bestScore) {
                bestScore = s;
                only = c;
                ties = 1;
            } else if (s == bestScore) {
                ties++;
            }
        }
        if (only != null && ties == 1) return new Result(only.aptSeq, "NAME");
        return new Result(null, "NONE");
    }

    /** 이름이 가장 닮은 하나. 닮은 것이 없거나(점수 0) 1등이 둘 이상이면 null. */
    static Complex bestByName(String name, List<Complex> pool) {
        Complex best = null;
        int bestScore = 0;
        int ties = 0;
        for (Complex c : pool) {
            int s = nameScore(name, c.aptNm);
            if (s > bestScore) {
                bestScore = s;
                best = c;
                ties = 1;
            } else if (s == bestScore && s > 0) {
                ties++;
            }
        }
        if (best == null || ties > 1) return null;
        return best;
    }

    private static boolean sameUmd(Complex c, Kapt k) {
        if (c.umdCd != null && k.umdCd != null) return c.umdCd.equals(k.umdCd);
        // 전월세에만 있는 단지는 읍면동 코드가 없다 — 이름으로 본다
        return c.umdNm != null && k.umdNm != null && c.umdNm.equals(k.umdNm);
    }

    private static boolean eq(String a, String b) {
        return a != null && a.equals(b);
    }
}
