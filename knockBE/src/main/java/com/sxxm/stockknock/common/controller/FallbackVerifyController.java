package com.sxxm.stockknock.common.controller;

import com.sxxm.stockknock.news.entity.BriefingStatus;
import com.sxxm.stockknock.news.entity.MarketBriefing;
import com.sxxm.stockknock.news.service.MarketBriefingService;
import com.sxxm.stockknock.youtube.service.YoutubeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * FastAPI 장애 시 GPT 폴백 수동 검증용.
 * app.internal-trigger.enabled=true 일 때만 빈이 등록된다.
 * 관리자 인증이 필요하며 운영 프로필에서는 등록하지 않는다.
 */
@org.springframework.context.annotation.Profile("!prod & !supabase")
@RestController
@RequestMapping("/api/internal/fallback-verify")
@ConditionalOnProperty(name = "app.internal-trigger.enabled", havingValue = "true")
public class FallbackVerifyController {

    private static final Logger log = LoggerFactory.getLogger(FallbackVerifyController.class);

    private final MarketBriefingService marketBriefingService;
    private final YoutubeService youtubeService;

    public FallbackVerifyController(
            MarketBriefingService marketBriefingService,
            YoutubeService youtubeService) {
        this.marketBriefingService = marketBriefingService;
        this.youtubeService = youtubeService;
    }

    @PostMapping("/market-briefing")
    public ResponseEntity<Map<String, Object>> generateMarketBriefing(
            @RequestParam(defaultValue = "true") boolean forceRefresh) {
        log.info("[fallback-verify] 시장 브리핑 트리거 forceRefresh={}", forceRefresh);
        boolean generated = marketBriefingService.generateTodayGlobalBriefing(forceRefresh);
        MarketBriefing stored = marketBriefingService.findTodayGlobalBriefing().orElse(null);

        Map<String, Object> body = new HashMap<>();
        body.put("generated", generated);
        body.put("status", stored != null && stored.getStatus() != null ? stored.getStatus().name() : null);
        body.put("hasContent", stored != null && stored.getContent() != null && !stored.getContent().isBlank());
        body.put("contentLength", stored != null && stored.getContent() != null ? stored.getContent().length() : 0);
        body.put("successStatus", BriefingStatus.SUCCESS.name());
        return ResponseEntity.ok(body);
    }

    @PostMapping("/youtube")
    public ResponseEntity<Map<String, Object>> analyzeYoutubeFixture() {
        log.info("[fallback-verify] 유튜브 분석 트리거");
        return ResponseEntity.ok(youtubeService.analyzeFallbackVerifyFixture());
    }
}
