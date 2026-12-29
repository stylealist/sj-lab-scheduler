package com.example.scheduler.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class KaptMatcherTest {

    @Test
    void parseLotReadsJibunAfterDong() {
        assertArrayEquals(new Object[] {false, 316, 0}, KaptMatcher.parseLot("서울특별시 강남구 대치동 316 은마아파트"));
        assertArrayEquals(new Object[] {false, 19, 3}, KaptMatcher.parseLot("서울특별시 송파구 잠실동 19-3 잠실엘스"));
        assertArrayEquals(new Object[] {false, 123, 0}, KaptMatcher.parseLot("서울특별시 중구 회현동1가 123 남산롯데캐슬"));
        assertArrayEquals(new Object[] {true, 12, 3}, KaptMatcher.parseLot("경기도 화성시 봉담읍 동화리 산 12-3 어떤아파트"));
        assertNull(KaptMatcher.parseLot("서울특별시 강남구 대치동"));
        assertNull(KaptMatcher.parseLot(null));
    }

    @Test
    void parseRoadReadsRoadAndBuildingNumber() {
        assertArrayEquals(new Object[] {"삼성로", 212}, KaptMatcher.parseRoad("서울특별시 강남구 삼성로 212"));
        assertArrayEquals(new Object[] {"광교중앙로", 140}, KaptMatcher.parseRoad("경기도 수원시 영통구 광교중앙로 140 (하동, 광교자연앤힐스테이트)"));
        assertArrayEquals(new Object[] {"테헤란로7길", 22}, KaptMatcher.parseRoad("서울특별시 강남구 테헤란로7길 22-3"));
        assertNull(KaptMatcher.parseRoad("서울특별시 강남구 대치동 316"));
    }

    @Test
    void nameScoreKeepsComplexNumbers() {
        assertEquals(3, KaptMatcher.nameScore("은마아파트", "은마"));
        assertEquals(3, KaptMatcher.nameScore("래미안 대치 팰리스", "래미안대치팰리스"));
        assertEquals(2, KaptMatcher.nameScore("잠실엘스아파트", "엘스"));
        assertEquals(0, KaptMatcher.nameScore("은마", "선경"));
        // 1단지와 2단지는 같은 이름이 아니다
        assertEquals(1, KaptMatcher.nameScore("개포주공1단지", "개포주공2단지"));
    }

    @Test
    void matchesByLotFirst() {
        KaptMatcher.Kapt k = kapt("A1", "은마아파트", "11680", "10600", 316, 0, "삼성로", 212);
        List<KaptMatcher.Complex> pool = List.of(
                complex("11680-218", "은마", "11680", "10600", 316, 0, "삼성로", 212),
                complex("11680-999", "선경", "11680", "10600", 503, 0, "삼성로", 150));
        KaptMatcher.Result r = KaptMatcher.match(k, pool);
        assertEquals("11680-218", r.aptSeq);
        assertEquals("JIBUN", r.method);
    }

    @Test
    void sameLotIsSplitByName() {
        KaptMatcher.Kapt k = kapt("A2", "개포주공2단지", "11680", "10300", 12, 0, null, null);
        List<KaptMatcher.Complex> pool = List.of(
                complex("11680-1", "개포주공1단지", "11680", "10300", 12, 0, null, null),
                complex("11680-2", "개포주공2단지", "11680", "10300", 12, 0, null, null));
        KaptMatcher.Result r = KaptMatcher.match(k, pool);
        assertEquals("11680-2", r.aptSeq);
        assertEquals("JIBUN_NAME", r.method);
    }

    @Test
    void sameLotWithUnrelatedNamesIsNotGuessed() {
        KaptMatcher.Kapt k = kapt("A3", "하늘마을", "11680", "10300", 12, 0, null, null);
        List<KaptMatcher.Complex> pool = List.of(
                complex("11680-1", "개포주공1단지", "11680", "10300", 12, 0, null, null),
                complex("11680-2", "개포주공2단지", "11680", "10300", 12, 0, null, null));
        KaptMatcher.Result r = KaptMatcher.match(k, pool);
        assertNull(r.aptSeq);
        assertEquals("NONE", r.method);
    }

    @Test
    void fallsBackToRoadThenName() {
        KaptMatcher.Kapt road = kapt("A4", "도곡렉슬", "11680", "11800", 999, 0, "선릉로", 221);
        List<KaptMatcher.Complex> pool = List.of(
                complex("11680-527", "도곡렉슬", "11680", "11800", 527, 0, "선릉로", 221));
        assertEquals("ROAD", KaptMatcher.match(road, pool).method);

        KaptMatcher.Kapt name = kapt("A5", "도곡렉슬아파트", "11680", "11800", null, null, null, null);
        KaptMatcher.Result r = KaptMatcher.match(name, pool);
        assertEquals("11680-527", r.aptSeq);
        assertEquals("NAME", r.method);
    }

    /** 2026-12-28 강남구 첫 수집: 실거래 이름 "대치" 가 "대치선경" · "대치미도맨션" 둘 다에 붙었다. */
    @Test
    void dongNameAloneDoesNotMatchByContainment() {
        KaptMatcher.Kapt k = kapt("A7", "대치선경", "11680", "10600", null, null, null, null);
        k.umdNm = "대치동";
        KaptMatcher.Complex c = complex("11680-50", "대치", "11680", "10600", 1, 0, null, null);
        c.umdNm = "대치동";
        KaptMatcher.Result r = KaptMatcher.match(k, List.of(c));
        assertNull(r.aptSeq);
        assertEquals("NONE", r.method);

        // 동 이름을 떼고도 남는 이름이면 그대로 맞춘다
        KaptMatcher.Kapt k2 = kapt("A8", "삼성청구타운", "11680", "10500", null, null, null, null);
        k2.umdNm = "삼성동";
        KaptMatcher.Complex c2 = complex("11680-60", "청구아파트", "11680", "10500", 1, 0, null, null);
        assertEquals("NAME", KaptMatcher.match(k2, List.of(c2)).method);
    }

    @Test
    void complexWithoutUmdCodeMatchesByUmdName() {
        KaptMatcher.Kapt k = kapt("A6", "덕운포레스트힐", "11410", "11500", 40, 1, null, null);
        k.umdNm = "홍은동";
        KaptMatcher.Complex c = complex("11410-3674", "덕운포레스트힐", "11410", null, 40, 1, null, null);
        c.umdNm = "홍은동";
        assertEquals("JIBUN", KaptMatcher.match(k, List.of(c)).method);
    }

    private static KaptMatcher.Kapt kapt(String code, String name, String sgg, String umd,
                                         Integer bon, Integer bu, String road, Integer roadBon) {
        KaptMatcher.Kapt k = new KaptMatcher.Kapt();
        k.kaptCode = code;
        k.kaptName = name;
        k.sggCd = sgg;
        k.umdCd = umd;
        k.bonbun = bon;
        k.bubun = bu;
        k.san = bon == null ? null : Boolean.FALSE;
        k.roadNm = road;
        k.roadBonbun = roadBon;
        return k;
    }

    private static KaptMatcher.Complex complex(String seq, String name, String sgg, String umd,
                                               Integer bon, Integer bu, String road, Integer roadBon) {
        KaptMatcher.Complex c = new KaptMatcher.Complex();
        c.aptSeq = seq;
        c.aptNm = name;
        c.sggCd = sgg;
        c.umdCd = umd;
        c.bonbun = bon;
        c.bubun = bu;
        c.roadNm = road;
        c.roadBonbun = roadBon;
        return c;
    }
}
