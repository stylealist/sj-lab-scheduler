package com.example.scheduler.controller;

import com.example.scheduler.service.EstateGeocodeService;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 아파트 단지 좌표 채우기(지도용) 수동 트리거.
 *
 * <p>cron 으로 돌리지 않는다 — 한 번 받으면 끝나는 작업이고, 공공 API 하루 한도 때문에
 * <b>사람이 보면서 나눠 돌리는</b> 편이 안전하기 때문이다. 진행은 드라이버 스크립트
 * {@code sj-lab/scripts/estate-geocode.ps1} 가 맡는다(절차는 같은 저장소
 * {@code docs/estate-geocode-workflow.md}).
 *
 * <p>순서
 * <ol>
 *   <li>{@code /scheduler/estate/complex/sync} — 거래 표에서 단지를 긁어 넣는다(좌표 없음)</li>
 *   <li>{@code /scheduler/estate/complex/geocode?limit=200} — 좌표를 채운다(여러 번 호출)</li>
 *   <li>{@code /scheduler/estate/complex/stats} — 진행 상황 확인</li>
 * </ol>
 *
 * <p><b>표가 없으면 500 이 난다</b> — 먼저 {@code sj-lab/db/estate/estate_apt_complex.sql} 을
 * 담당자가 실행해야 한다.
 */
@RestController
public class EstateGeocodeController {

    private static final Logger log = LoggerFactory.getLogger(EstateGeocodeController.class);

    private final EstateGeocodeService geocodeService;

    public EstateGeocodeController(EstateGeocodeService geocodeService) {
        this.geocodeService = geocodeService;
    }

    /** 거래 표 → 단지 마스터. 여러 번 돌려도 좌표는 지워지지 않는다. */
    @GetMapping("/estate/complex/sync")
    public ResponseEntity<Map<String, Object>> sync(
            @RequestParam(required = false) String sggCd) {
        log.info(">> 단지 마스터 동기화 시작 (sggCd={})", sggCd == null ? "전체" : sggCd);
        Map<String, Object> stats = geocodeService.syncComplexes(sggCd);
        log.info(">> 단지 마스터 동기화 완료: {}", stats);
        return ResponseEntity.ok(stats);
    }

    /**
     * 좌표를 받지 못한 단지 {@code limit} 개를 처리한다.
     *
     * <p>응답의 {@code quotaExceeded} 가 true 면 <b>하루 한도에 걸려 중단</b>된 것이다 —
     * 드라이버는 기다렸다가 다시 부른다(건너뛰면 그만큼 구멍이 남는다).
     */
    @GetMapping("/estate/complex/geocode")
    public ResponseEntity<Map<String, Object>> geocode(
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String sggCd) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.geocodeBatch(size, sggCd);
        log.info(">> 단지 좌표 채우기: {}", result);
        return ResponseEntity.ok(result);
    }

    /**
     * 단지 영역을 {@code limit} 개 채운다.
     *
     * <p>좌표를 받은 뒤에 덧씌우는 <b>2차 패스</b>다. 브이월드 키가 없으면 아무것도 바꾸지 않고
     * "키 없음"만 답한다.
     *
     * <p><b>{@code mode=site}(기본)는 대지(지적도 필지)</b>를 영역으로 쓴다 — 건물만 받으면 그
     * 지번에 선 동들만 그려져 여러 지번에 걸친 단지가 실제의 몇 분의 일로 나왔다(2026-10-21
     * 실측 파크리오 1만㎡ / 실제 23만㎡대). 이 모드는 건물로 받아 둔 단지도 다시 고른다.
     * {@code mode=bldg} 를 주면 종전처럼 건물 외곽으로만 받는다(비교용).
     */
    @GetMapping("/estate/complex/boundary")
    public ResponseEntity<Map<String, Object>> boundary(
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "site") String mode,
            @RequestParam(required = false) String aptSeq) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.boundaryBatch(size, sggCd, mode, aptSeq);
        log.info(">> 단지 테두리 받기: {}", result);
        return ResponseEntity.ok(result);
    }

    /** 받아 둔 테두리를 지운다(기준이 바뀌어 다시 받을 때). **좌표는 지우지 않는다.** */
    @GetMapping("/estate/complex/boundary/reset")
    public ResponseEntity<Map<String, Object>> boundaryReset(
            @RequestParam(required = false) String sggCd) {
        int cleared = geocodeService.resetBoundaries(sggCd);
        log.info(">> 단지 테두리 초기화: {}건", cleared);
        return ResponseEntity.ok(Map.of("cleared", cleared));
    }

    /** 진행 상황만 본다(호출 한도를 쓰지 않는다). */
    @GetMapping("/estate/complex/stats")
    public ResponseEntity<Map<String, Object>> stats(
            @RequestParam(required = false) String sggCd) {
        return ResponseEntity.ok(Map.of(
                "configured", geocodeService.isConfigured(),
                "stats", geocodeService.stats(sggCd)));
    }

    // ── 오피스텔 단지 마스터(estate.offi_complex) ────────────────────────────

    /** 오피스텔 거래 표 → estate.offi_complex 동기화(기존 좌표 유지). */
    @GetMapping("/estate/offi/complex/sync")
    public ResponseEntity<Map<String, Object>> syncOffi(
            @RequestParam(required = false) String sggCd) {
        log.info(">> 오피스텔 단지 마스터 동기화 시작 (sggCd={})", sggCd == null ? "전체" : sggCd);
        Map<String, Object> stats = geocodeService.syncOffiComplexes(sggCd);
        log.info(">> 오피스텔 단지 마스터 동기화 완료: {}", stats);
        return ResponseEntity.ok(stats);
    }

    /** 오피스텔 단지 좌표 채우기(VWorld → Kakao 폴백). */
    @GetMapping("/estate/offi/complex/geocode")
    public ResponseEntity<Map<String, Object>> geocodeOffi(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.geocodeOffiBatch(size, sggCd);
        log.info(">> 오피스텔 단지 좌표 채우기: {}", result);
        return ResponseEntity.ok(result);
    }

    /** 오피스텔 필지 테두리 채우기(VWorld 연속지적도). */
    @GetMapping("/estate/offi/complex/boundary")
    public ResponseEntity<Map<String, Object>> boundaryOffi(
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String sggCd) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.boundaryOffiBatch(size, sggCd);
        log.info(">> 오피스텔 단지 테두리 채우기: {}", result);
        return ResponseEntity.ok(result);
    }

    /** 오피스텔 단지 좌표 진행 상황. */
    @GetMapping("/estate/offi/complex/stats")
    public ResponseEntity<Map<String, Object>> statsOffi(
            @RequestParam(required = false) String sggCd) {
        return ResponseEntity.ok(Map.of(
                "configured", geocodeService.isOffiConfigured(),
                "stats", geocodeService.offiStats(sggCd)));
    }

    // ── 연립·다세대(빌라) 단지 마스터(estate.rh_complex) ─────────────────────

    /** 연립·다세대 거래 표 → estate.rh_complex 동기화(기존 좌표·테두리 유지). */
    @GetMapping("/estate/rh/complex/sync")
    public ResponseEntity<Map<String, Object>> syncRh(
            @RequestParam(required = false) String sggCd) {
        log.info(">> 연립·다세대 단지 마스터 동기화 시작 (sggCd={})", sggCd == null ? "전체" : sggCd);
        Map<String, Object> stats = geocodeService.syncRhComplexes(sggCd);
        log.info(">> 연립·다세대 단지 마스터 동기화 완료: {}", stats);
        return ResponseEntity.ok(stats);
    }

    /** 기존 동별 법정동코드 + 지번으로 미처리 연립·다세대 19자리 PNU 일괄 조립. */
    @GetMapping("/estate/rh/complex/derive-pnu")
    public ResponseEntity<Map<String, Object>> deriveRhPnu(
            @RequestParam(required = false) String sggCd) {
        log.info(">> 연립·다세대 PNU 일괄 조립 시작 (sggCd={})", sggCd == null ? "전체" : sggCd);
        Map<String, Object> res = geocodeService.deriveRhPnus(sggCd);
        log.info(">> 연립·다세대 PNU 일괄 조립 완료: {}", res);
        return ResponseEntity.ok(res);
    }

    /** 연립·다세대 단지 좌표 채우기(Kakao 우선 PNU·도로명 동시 확보, 병렬 + 동일 지번 공유). */
    @GetMapping("/estate/rh/complex/geocode")
    public ResponseEntity<Map<String, Object>> geocodeRh(
            @RequestParam(defaultValue = "500") int limit,
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "6") int concurrency,
            @RequestParam(defaultValue = "kakao") String provider,
            @RequestParam(defaultValue = "true") boolean includeStats) {
        int size = Math.max(1, Math.min(limit, 2000));
        Map<String, Object> result = geocodeService.geocodeRhBatch(size, sggCd, concurrency, provider, includeStats);
        log.info(">> 연립·다세대 단지 좌표 채우기: {}", result);
        return ResponseEntity.ok(result);
    }

    /** 연립·다세대 필지 테두리 채우기(VWorld 연속지적도, 동일 PNU 공유 + 서킷 브레이커). */
    @GetMapping("/estate/rh/complex/boundary")
    public ResponseEntity<Map<String, Object>> boundaryRh(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "1") int concurrency,
            @RequestParam(defaultValue = "true") boolean includeStats) {
        int size = Math.max(1, Math.min(limit, 2000));
        Map<String, Object> result = geocodeService.boundaryRhBatch(size, sggCd, concurrency, includeStats);
        log.info(">> 연립·다세대 단지 테두리 채우기: {}", result);
        return ResponseEntity.ok(result);
    }

    /** 연립·다세대 필지 테두리 법정동 대량 수집(VWorld pnu:like:{bjd10}, size=1000). */
    @GetMapping("/estate/rh/complex/boundary/bulk")
    public ResponseEntity<Map<String, Object>> boundaryRhBulk(
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(defaultValue = "5") int minPnus,
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "true") boolean includeStats) {
        int dongs = Math.max(1, Math.min(limit, 50));
        int min = Math.max(1, minPnus);
        Map<String, Object> result = geocodeService.boundaryRhBulkBatch(dongs, min, sggCd, includeStats);
        log.info(">> 연립·다세대 벌크 테두리 채우기: {}", result);
        return ResponseEntity.ok(result);
    }

    /** 연립·다세대 단지 좌표·테두리 진행 상황. */
    @GetMapping("/estate/rh/complex/stats")
    public ResponseEntity<Map<String, Object>> statsRh(
            @RequestParam(required = false) String sggCd) {
        return ResponseEntity.ok(Map.of(
                "configured", geocodeService.isOffiConfigured(),
                "stats", geocodeService.rhStats(sggCd)));
    }

    // ── 미확보 좌표 · 바운더리 복구(Kakao 주소/키워드 + VWorld POINT 필지) ───

    @GetMapping("/estate/complex/recover")
    public ResponseEntity<Map<String, Object>> recoverApt(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.recoverAptMissing(size, sggCd);
        log.info(">> 아파트 미확보 좌표·바운더리 복구: {}", result);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/estate/offi/complex/recover")
    public ResponseEntity<Map<String, Object>> recoverOffi(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.recoverOffiMissing(size, sggCd);
        log.info(">> 오피스텔 미확보 좌표·바운더리 복구: {}", result);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/estate/rh/complex/recover-boundary")
    public ResponseEntity<Map<String, Object>> recoverRhBoundary(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "true") boolean includeStats) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.recoverRhPointBoundary(size, sggCd, includeStats);
        log.info(">> 빌라 좌표기반 바운더리 복구: {}", result);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/estate/rh/complex/recover-failed")
    public ResponseEntity<Map<String, Object>> recoverRhFailed(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "true") boolean includeStats) {
        int size = Math.max(1, Math.min(limit, 1000));
        Map<String, Object> result = geocodeService.recoverRhFailedKeyword(size, sggCd, includeStats);
        log.info(">> 빌라 실패건 키워드·바운더리 복구: {}", result);
        return ResponseEntity.ok(result);
    }
}
