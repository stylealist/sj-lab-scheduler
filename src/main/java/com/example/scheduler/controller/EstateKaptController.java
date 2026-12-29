package com.example.scheduler.controller;

import com.example.scheduler.service.EstateKaptService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 공동주택 단지 기본 정보(K-apt) 수집 트리거(2026-12-28).
 *
 * <p>처음 채울 때는 사람이 나눠 돌린다 — 단지가 1만 9천여 곳이고 기본 · 상세 정보가 단지마다 한 번씩이라
 * 개발계정 하루 한도(기능마다 1만 번 안팎)로 이틀쯤 걸린다. 순서는
 * {@code list → basis(여러 번) → detail(여러 번) → match}, 진행은 {@code stats}.
 *
 * <p>다 채운 뒤에는 <b>일요일 02:30</b> cron 이 새 단지만 이어 받는다(목록 → 아직 안 받은 단지 →
 * 맞추기). 자료가 자주 바뀌지 않아 매주 한 번이면 충분하다.
 *
 * <p>표가 없으면 아무것도 하지 않고 {@code NO_TABLE} 로 답한다 —
 * {@code sj-lab/db/estate/estate_apt_kapt.sql} 을 담당자가 먼저 실행할 것.
 */
@RestController
public class EstateKaptController {

    private static final Logger log = LoggerFactory.getLogger(EstateKaptController.class);
    private static final int WEEKLY_LIMIT = 3000;

    private final EstateKaptService kaptService;

    public EstateKaptController(EstateKaptService kaptService) {
        this.kaptService = kaptService;
    }

    @GetMapping("/estate/kapt/list")
    public ResponseEntity<Map<String, Object>> list() {
        Map<String, Object> r = kaptService.syncList();
        log.info(">> K-apt 단지 목록: {}", r);
        return ResponseEntity.ok(r);
    }

    @GetMapping("/estate/kapt/basis")
    public ResponseEntity<Map<String, Object>> basis(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd) {
        Map<String, Object> r = kaptService.fetchBasis(Math.max(1, Math.min(limit, 5000)), sggCd);
        log.info(">> K-apt 기본 정보: {}", r);
        return ResponseEntity.ok(r);
    }

    @GetMapping("/estate/kapt/detail")
    public ResponseEntity<Map<String, Object>> detail(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String sggCd) {
        Map<String, Object> r = kaptService.fetchDetail(Math.max(1, Math.min(limit, 5000)), sggCd);
        log.info(">> K-apt 상세 정보: {}", r);
        return ResponseEntity.ok(r);
    }

    /** {@code all=true} 면 이미 맞춘 단지도 다시 맞춘다(규칙을 고친 뒤). */
    @GetMapping("/estate/kapt/match")
    public ResponseEntity<Map<String, Object>> match(
            @RequestParam(required = false) String sggCd,
            @RequestParam(defaultValue = "false") boolean all) {
        Map<String, Object> r = kaptService.match(sggCd, !all);
        log.info(">> K-apt 맞추기: {}", r);
        return ResponseEntity.ok(r);
    }

    @GetMapping("/estate/kapt/stats")
    public ResponseEntity<Map<String, Object>> stats() {
        return ResponseEntity.ok(kaptService.stats());
    }

    /**
     * 매주 일요일 02:30 — 새로 생긴 단지만 이어 받는다. 02:00 관공서 다음, 03:10 어린이집 앞이다.
     * 한 단계가 멈추면(미신청 · 한도) 다음 단계는 건너뛰지 않고 그대로 부른다 — 맞추기는 키가 필요 없다.
     */
    @Scheduled(cron = "0 30 2 * * SUN", zone = "Asia/Seoul")
    public void weekly() {
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("list", kaptService.syncList());
        all.put("basis", kaptService.fetchBasis(WEEKLY_LIMIT, null));
        all.put("detail", kaptService.fetchDetail(WEEKLY_LIMIT, null));
        all.put("match", kaptService.match(null, true));
        log.info(">> K-apt 주간 수집: {}", all);
    }
}
