package com.example.scheduler.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RtmsSggCodeTest {

    @Test
    void 광주_전남은_새_코드로_묻는다() {
        assertEquals("12300", RtmsSggCode.queryCode("29170")); // 광주 북구
        assertEquals("12110", RtmsSggCode.queryCode("46110")); // 목포시
        assertEquals("12190", RtmsSggCode.queryCode("46230")); // 광양시 — 끝자리가 같지 않다
        assertEquals("12740", RtmsSggCode.queryCode("46770")); // 고흥군
    }

    @Test
    void 다른_지역은_그대로_묻는다() {
        assertEquals("11680", RtmsSggCode.queryCode("11680"));
        assertEquals("41135", RtmsSggCode.queryCode("41135"));
        assertFalse(RtmsSggCode.isRemapped("11680"));
    }

    @Test
    void 저장은_옛_코드로_되돌린다() {
        assertEquals("29170", RtmsSggCode.storedCode("12300"));
        assertEquals("46910", RtmsSggCode.storedCode("12870"));
        assertEquals("11680", RtmsSggCode.storedCode("11680"));
    }

    @Test
    void 짝은_27곳이고_겹치지_않는다() {
        assertEquals(27, RtmsSggCode.size());
        Set<String> seen = new HashSet<>();
        for (String old : List.of("29110", "29140", "29155", "29170", "29200", "46110", "46130", "46150",
                "46170", "46230", "46710", "46720", "46730", "46770", "46780", "46790", "46800", "46810",
                "46820", "46830", "46840", "46860", "46870", "46880", "46890", "46900", "46910")) {
            assertTrue(RtmsSggCode.isRemapped(old), old);
            String q = RtmsSggCode.queryCode(old);
            assertTrue(q.startsWith("12"), old);
            assertTrue(seen.add(q), "새 코드가 겹친다: " + q);
            assertEquals(old, RtmsSggCode.storedCode(q));
        }
    }

    @Test
    void 받은_거래의_시군구만_옛_코드로_바꾸고_단지_키는_둔다() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("sggCd", "12300");
        item.put("aptSeq", "29170-723");
        item.put("roadNmSggCd", "12300");
        Map<String, Object> other = new LinkedHashMap<>();
        other.put("sggCd", "11680");
        List<Map<String, Object>> items = new ArrayList<>(List.of(item, other));

        assertEquals(1, RtmsSggCode.restoreStoredCodes(items));
        assertEquals("29170", item.get("sggCd"));
        assertEquals("29170-723", item.get("aptSeq"));
        assertEquals("12300", item.get("roadNmSggCd"));
        assertEquals("11680", other.get("sggCd"));
        assertEquals(0, RtmsSggCode.restoreStoredCodes(null));
    }

    @Test
    void 필지_번호는_앞_5자리만_바꾼다() {
        // 지적도 · 지오코더는 새 코드, 건물관리번호는 옛 코드(2026-12-30 실측 광주 동구 동명동 166-1)
        assertEquals("1221010800101660001", RtmsSggCode.toNewPrefix("2911010800101660001"));
        assertEquals("2911010800101660001", RtmsSggCode.toOldPrefix("1221010800101660001"));
        assertEquals("1221010800", RtmsSggCode.toNewPrefix("2911010800"));
        // 이미 그 꼴이거나 다른 지역이면 그대로
        assertEquals("1221010800101660001", RtmsSggCode.toNewPrefix("1221010800101660001"));
        assertEquals("1168010300109440000", RtmsSggCode.toNewPrefix("1168010300109440000"));
        assertEquals("1168010300109440000", RtmsSggCode.toOldPrefix("1168010300109440000"));
        assertEquals("", RtmsSggCode.toNewPrefix(""));
        assertEquals(null, RtmsSggCode.toOldPrefix(null));
    }
}
