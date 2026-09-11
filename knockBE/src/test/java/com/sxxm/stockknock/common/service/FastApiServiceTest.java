package com.sxxm.stockknock.common.service;

import com.sxxm.stockknock.common.exception.FastApiClientException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FastApiServiceTest {

    private MockWebServer server;
    private FastApiService fastApiService;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        WebClient client = WebClient.builder()
                .baseUrl(server.url("/").toString())
                .build();
        fastApiService = new FastApiService();
        ReflectionTestUtils.setField(fastApiService, "fastApiClient", client);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void chatWithAI_success() throws InterruptedException {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"response\":\"현재 기준으로 보면 분석 결과입니다.\",\"conversation_type\":\"general\"}"));

        String result = fastApiService.chatWithAI("삼성전자 전망은?", 1L, "user: 이전 질문").block();

        assertThat(result).isEqualTo("현재 기준으로 보면 분석 결과입니다.");

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request).isNotNull();
        assertThat(request.getPath()).isEqualTo("/api/ai/chat");
        String body = request.getBody().readUtf8();
        assertThat(body).contains("삼성전자 전망은?");
        assertThat(body).doesNotContain("OPENAI_API_KEY");
    }

    @Test
    void chatWithAI_invalidRequest_mapsTo400() {
        server.enqueue(new MockResponse()
                .setResponseCode(422)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"질문 내용이 필요합니다.\"}"));

        assertThatThrownBy(() -> fastApiService.chatWithAI(" ", 1L, "").block())
                .isInstanceOf(FastApiClientException.class)
                .hasMessageContaining("요청 내용이 올바르지 않습니다.");
    }

    @Test
    void chatWithAI_rateLimit_mapsTo429() {
        server.enqueue(new MockResponse()
                .setResponseCode(429)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"AI 요청이 많아 잠시 후 다시 시도해주세요.\"}"));

        assertThatThrownBy(() -> fastApiService.chatWithAI("질문", 1L, "").block())
                .isInstanceOf(FastApiClientException.class)
                .hasMessageContaining("잠시 후")
                .extracting(ex -> ((FastApiClientException) ex).getStatusCode())
                .isEqualTo(429);
    }

    @Test
    void chatWithAI_serverError_doesNotExposeInternalDetails() {
        server.enqueue(new MockResponse()
                .setResponseCode(500)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"Incorrect API key provided: sk-secret\"}"));

        assertThatThrownBy(() -> fastApiService.chatWithAI("질문", 1L, "").block())
                .isInstanceOf(FastApiClientException.class)
                .hasMessage("AI 서비스 오류가 발생했습니다.")
                .hasMessageNotContaining("sk-secret");
    }

    @Test
    void analyzePortfolio_success() {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"analysis\":\"포트폴리오 분석 결과\"}"));

        Map<String, Object> result = fastApiService.analyzePortfolio(
                Map.of("portfolio_summary", "- 삼성전자 10주")
        ).block();

        assertThat(result).isNotNull();
        assertThat(result.get("analysis")).isEqualTo("포트폴리오 분석 결과");
    }

    @Test
    void generateMarketBriefing_success() throws InterruptedException {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"briefing\":\"코스피는 강보합으로 출발했다.\"}"));

        String result = fastApiService.generateMarketBriefing("2026-09-10", "코스피 0.4%").block();

        assertThat(result).isEqualTo("코스피는 강보합으로 출발했다.");
        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request).isNotNull();
        assertThat(request.getPath()).isEqualTo("/api/ai/market-briefing");
        String body = request.getBody().readUtf8();
        assertThat(body).contains("2026-09-10");
        assertThat(body).doesNotContain("OPENAI_API_KEY");
    }

    @Test
    void generateMarketBriefing_rateLimit_mapsTo429() {
        server.enqueue(new MockResponse()
                .setResponseCode(429)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"AI 요청이 많아 잠시 후 다시 시도해주세요.\"}"));

        assertThatThrownBy(() -> fastApiService.generateMarketBriefing("2026-09-10", null).block())
                .isInstanceOf(FastApiClientException.class)
                .satisfies(ex -> {
                    FastApiClientException error = (FastApiClientException) ex;
                    assertThat(error.getStatusCode()).isEqualTo(429);
                    assertThat(error.shouldFallbackToGpt()).isFalse();
                    assertThat(error.getMessage()).contains("잠시 후");
                });
    }

    @Test
    void generateMarketBriefing_serverError_doesNotExposeInternalDetails() {
        server.enqueue(new MockResponse()
                .setResponseCode(500)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"Incorrect API key provided: sk-secret\"}"));

        assertThatThrownBy(() -> fastApiService.generateMarketBriefing("2026-09-10", "").block())
                .isInstanceOf(FastApiClientException.class)
                .hasMessage("AI 서비스 오류가 발생했습니다.")
                .hasMessageNotContaining("sk-secret")
                .extracting(ex -> ((FastApiClientException) ex).shouldFallbackToGpt())
                .isEqualTo(true);
    }

    @Test
    void analyzeYoutube_success() throws InterruptedException {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"summary\":\"반도체 업황 회복을 기대한다.\",\"key_stocks\":[\"005930\"],\"forecast_period\":\"중기\",\"sentiment\":\"positive\",\"ai_comment\":\"수급을 확인하라.\"}"));

        Map<String, Object> result = fastApiService.analyzeYoutube(
                "채널", "이번 주 전망", "삼성전자 이야기를 합니다."
        ).block();

        assertThat(result).isNotNull();
        assertThat(result.get("summary")).isEqualTo("반도체 업황 회복을 기대한다.");
        assertThat(result.get("forecast_period")).isEqualTo("중기");

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request).isNotNull();
        assertThat(request.getPath()).isEqualTo("/api/ai/analyze-youtube");
        String body = request.getBody().readUtf8();
        assertThat(body).contains("삼성전자 이야기를 합니다.");
        assertThat(body).doesNotContain("OPENAI_API_KEY");
    }

    @Test
    void analyzeYoutube_invalidRequest_mapsTo400() {
        server.enqueue(new MockResponse()
                .setResponseCode(422)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"영상 자막 또는 설명이 필요합니다.\"}"));

        assertThatThrownBy(() -> fastApiService.analyzeYoutube("채널", "제목", " ").block())
                .isInstanceOf(FastApiClientException.class)
                .hasMessageContaining("요청 내용이 올바르지 않습니다.")
                .extracting(ex -> ((FastApiClientException) ex).shouldFallbackToGpt())
                .isEqualTo(false);
    }

    @Test
    void generateMarketBriefing_connectionFailure_isConnectionKindAndAllowsFallback() throws IOException {
        server.shutdown();

        assertThatThrownBy(() -> fastApiService.generateMarketBriefing("2026-09-10", "").block())
                .isInstanceOf(FastApiClientException.class)
                .satisfies(ex -> {
                    FastApiClientException error = (FastApiClientException) ex;
                    assertThat(error.getFailureKind()).isEqualTo(FastApiClientException.FailureKind.CONNECTION);
                    assertThat(error.getStatusCode()).isEqualTo(503);
                    assertThat(error.shouldFallbackToGpt()).isTrue();
                    assertThat(error.describeForLog()).contains("cause=CONNECTION");
                });
    }

    @Test
    void generateMarketBriefing_serverError_isHttpServerKind() {
        server.enqueue(new MockResponse()
                .setResponseCode(500)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"detail\":\"boom\"}"));

        assertThatThrownBy(() -> fastApiService.generateMarketBriefing("2026-09-10", "").block())
                .isInstanceOf(FastApiClientException.class)
                .satisfies(ex -> {
                    FastApiClientException error = (FastApiClientException) ex;
                    assertThat(error.getFailureKind()).isEqualTo(FastApiClientException.FailureKind.HTTP_SERVER);
                    assertThat(error.shouldFallbackToGpt()).isTrue();
                });
    }
}
