package com.example.scheduler.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** K-apt 응답 꼴(정상 · 목록 · 포털 관문 오류)을 DB 없이 읽어 본다. */
class EstateKaptServiceParseTest {

    @Test
    void readsListPage() {
        String body = "{\"response\":{\"header\":{\"resultCode\":\"00\",\"resultMsg\":\"NORMAL SERVICE.\"},"
                + "\"body\":{\"items\":[{\"as1\":\"서울특별시\",\"as2\":\"강남구\",\"as3\":\"대치동\",\"as4\":null,"
                + "\"bjdCode\":\"1168010600\",\"kaptCode\":\"A13579802\",\"kaptName\":\"은마아파트\"}],"
                + "\"numOfRows\":\"1\",\"pageNo\":\"1\",\"totalCount\":\"19234\"}}}";
        EstateKaptService.Reply r = new EstateKaptService.Reply();
        r.http = 200;
        EstateKaptService.parse(body, r);
        assertTrue(r.ok());
        assertEquals(19234, r.totalCount);
        Map<String, Object> row = EstateKaptService.listRow(r.items.get(0));
        assertEquals("A13579802", row.get("kaptCode"));
        assertEquals("11680", row.get("sggCd"));
        assertEquals("10600", row.get("umdCd"));
        assertNull(row.get("asRi"));
    }

    @Test
    void readsBasisItemObjectAndItemsItemArray() {
        String body = "{\"response\":{\"header\":{\"resultCode\":\"00\"},\"body\":{\"item\":{"
                + "\"kaptCode\":\"A13579802\",\"kaptName\":\"은마아파트\",\"kaptAddr\":\"서울특별시 강남구 대치동 316 은마아파트\","
                + "\"doroJuso\":\"서울특별시 강남구 삼성로 212\",\"kaptdaCnt\":\"4424\",\"kaptDongCnt\":\"28\","
                + "\"codeHeatNm\":\"중앙난방\",\"kaptBcompany\":\"한보주택\",\"kaptUsedate\":\"19791001\","
                + "\"KAPT_TOP_FLOOR\":\"14\",\"kaptMparea_85\":\"4424\",\"bjdCode\":\"1168010600\"}}}}";
        EstateKaptService.Reply r = new EstateKaptService.Reply();
        r.http = 200;
        EstateKaptService.parse(body, r);
        assertEquals(1, r.items.size());
        Map<String, Object> row = EstateKaptService.basisRow("A13579802", r.items.get(0));
        assertEquals(4424, row.get("households"));
        assertEquals(28, row.get("dongCnt"));
        assertEquals(316, row.get("jibunBonbun"));
        assertEquals("삼성로", row.get("roadNm"));
        assertEquals(212, row.get("roadBonbun"));
        assertEquals("19791001", row.get("useDate"));
        assertEquals(4424, row.get("hh85"));
        assertEquals("중앙난방", row.get("heatType"));

        String nested = "{\"response\":{\"header\":{\"resultCode\":\"000\"},\"body\":{\"items\":{\"item\":["
                + "{\"kaptCode\":\"A1\"},{\"kaptCode\":\"A2\"}]},\"totalCount\":2}}}";
        EstateKaptService.Reply r2 = new EstateKaptService.Reply();
        r2.http = 200;
        EstateKaptService.parse(nested, r2);
        assertEquals(2, r2.items.size());
        assertTrue(r2.ok());
    }

    @Test
    void gatewayErrorsBlockInsteadOfLookingEmpty() {
        String json = "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"SERVICE_KEY_IS_NOT_REGISTERED_ERROR\","
                + "\"returnAuthMsg\":\"등록되지 않은 서비스키\",\"returnReasonCode\":\"30\"}}}";
        EstateKaptService.Reply r = new EstateKaptService.Reply();
        r.http = 403;
        EstateKaptService.parse(json, r);
        assertTrue(r.blocked());
        assertFalse(r.ok());
        assertTrue(r.reason().startsWith("30 SERVICE_KEY_IS_NOT_REGISTERED_ERROR"));

        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><OpenAPI_ServiceResponse><cmmMsgHeader>"
                + "<errMsg>LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR</errMsg><returnReasonCode>22</returnReasonCode>"
                + "</cmmMsgHeader></OpenAPI_ServiceResponse>";
        EstateKaptService.Reply r2 = new EstateKaptService.Reply();
        r2.http = 200;
        EstateKaptService.parse(xml, r2);
        assertTrue(r2.blocked());

        // 04 는 멈출 일이 아니라 다시 부를 일이다(call 이 기다렸다 다시 부른다)
        String flaky = "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"HTTP_ERROR\","
                + "\"returnAuthMsg\":\"HTTP 에러\",\"returnReasonCode\":\"04\"}}}";
        EstateKaptService.Reply r3 = new EstateKaptService.Reply();
        r3.http = 200;
        EstateKaptService.parse(flaky, r3);
        assertEquals("04", r3.code);
        assertFalse(r3.blocked());
        assertFalse(r3.ok());
    }

    /** 2026-12-28 활용신청 뒤 받은 실제 응답(도곡현대그린)의 칸 이름 · 값 꼴 그대로. */
    @Test
    void readsRealBasisAndDetailReply() {
        String basis = "{\"response\":{\"body\":{\"item\":{\"kaptCode\":\"A13527002\",\"kaptName\":\"도곡현대그린\","
                + "\"kaptAddr\":\"서울특별시 강남구 도곡동 964 도곡현대그린\",\"codeSaleNm\":\"분양\",\"codeHeatNm\":\"지역난방\","
                + "\"kaptTarea\":21843.0,\"kaptDongCnt\":\"1\",\"kaptdaCnt\":\"342.0\",\"kaptBcompany\":\"현대산업개발\","
                + "\"codeAptNm\":\"아파트\",\"doroJuso\":\"서울특별시 강남구 논현로51길 25\",\"codeMgrNm\":\"자치관리\","
                + "\"codeHallNm\":\"계단식\",\"kaptUsedate\":\"20061019\",\"hoCnt\":171,\"kaptMparea60\":\"0.0\","
                + "\"kaptMparea85\":\"171.0\",\"kaptMparea135\":\"171.0\",\"kaptMparea136\":\"0.0\",\"privArea\":\"14518.56\","
                + "\"bjdCode\":\"1168011800\",\"kaptTopFloor\":\"18\",\"kaptBaseFloor\":\"2\"}},"
                + "\"header\":{\"resultCode\":\"00\",\"resultMsg\":\"NORMAL SERVICE.\"}}}";
        EstateKaptService.Reply r = new EstateKaptService.Reply();
        r.http = 200;
        EstateKaptService.parse(basis, r);
        assertTrue(r.ok());
        Map<String, Object> row = EstateKaptService.basisRow("A13527002", r.items.get(0));
        assertEquals(342, row.get("households"));
        assertEquals(1, row.get("dongCnt"));
        assertEquals(171, row.get("hoCnt"));
        assertEquals(964, row.get("jibunBonbun"));
        assertEquals("논현로51길", row.get("roadNm"));
        assertEquals(25, row.get("roadBonbun"));
        assertEquals("11680", row.get("sggCd"));
        assertEquals("20061019", row.get("useDate"));
        assertEquals(171, row.get("hh85"));
        assertEquals("계단식", row.get("hallType"));

        String detail = "{\"response\":{\"body\":{\"item\":{\"kaptCode\":\"A13527002\",\"codeStr\":\"철근콘크리트구조\","
                + "\"kaptdEcnt\":\"6\",\"kaptdPcnt\":\"30\",\"kaptdPcntu\":\"126\",\"kaptdCccnt\":\"32\","
                + "\"kaptdWtimebus\":\"10~15분이내\",\"subwayLine\":\"3호선\",\"subwayStation\":\"양재\","
                + "\"kaptdWtimesub\":\"10~15분이내\",\"groundElChargerCnt\":\"3\",\"undergroundElChargerCnt\":\"0\","
                + "\"lightPartition\":\"\"}},\"header\":{\"resultCode\":\"00\"}}}";
        EstateKaptService.Reply d = new EstateKaptService.Reply();
        d.http = 200;
        EstateKaptService.parse(detail, d);
        Map<String, Object> drow = EstateKaptService.detailRow("A13527002", d.items.get(0));
        assertEquals(30, drow.get("parkingGround"));
        assertEquals(126, drow.get("parkingUnder"));
        assertEquals(6, drow.get("elevatorCnt"));
        assertEquals(32, drow.get("cctvCnt"));
        assertEquals(3, drow.get("evChargerGround"));
        assertEquals(0, drow.get("evChargerUnder"));
        assertEquals("철근콘크리트구조", drow.get("structure"));
        assertEquals("양재", drow.get("subwayStation"));
    }

    @Test
    void numReadsDecimalAndCommas() {
        assertEquals(4424, EstateKaptService.num("4,424"));
        assertEquals(12, EstateKaptService.num("12.0"));
        assertNull(EstateKaptService.num("-"));
    }
}
