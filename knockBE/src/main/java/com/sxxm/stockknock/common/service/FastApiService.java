package com.sxxm.stockknock.common.service;

/**
 * FastAPI 서비스 클라이언트
 * 
 * 역할:
 * - Python FastAPI 서버와의 통신 담당
 * - WebClient를 사용한 비동기 HTTP 요청
 * - 주가 조회, AI 채팅, 뉴스 분석, 포트폴리오 분석, 시장 브리핑, 유튜브 분석 API 호출
 * - 타임아웃 및 에러 처리
 */
import com.sxxm.stockknock.common.exception.FastApiClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;

@Service
public class FastApiService {

    private static final Logger log = LoggerFactory.getLogger(FastApiService.class);
    private static final Duration AI_TIMEOUT = Duration.ofSeconds(90);
    private static final String GENERIC_AI_ERROR = "AI 서비스 오류가 발생했습니다.";

    @Autowired
    private WebClient fastApiClient;

    /**
     * FastAPI에서 현재 주가 조회
     */
    public Mono<BigDecimal> getCurrentPrice(String symbol) {
        return fastApiClient.get()
                .uri("/api/stock/{symbol}/price", symbol)
                .retrieve()
                .onStatus(status -> status.is4xxClientError() || status.is5xxServerError(),
                        response -> {
                            return response.bodyToMono(String.class)
                                    .flatMap(body -> Mono.error(new RuntimeException("FastAPI 오류: " + response.statusCode())));
                        })
                .bodyToMono(Map.class)
                .timeout(Duration.ofSeconds(10))
                .map(response -> {
                    Object price = response.get("price");
                    if (price == null) {
                        return null;  // null 반환
                    }
                    if (price instanceof Number) {
                        return BigDecimal.valueOf(((Number) price).doubleValue());
                    } else if (price instanceof String) {
                        return new BigDecimal((String) price);
                    }
                    return null;  // null 반환 (BigDecimal.ZERO 대신)
                })
                .doOnError(error -> {
                    // 에러 로그는 상위에서 처리
                })
                .onErrorReturn(null);  // null 반환 (BigDecimal.ZERO 대신)
    }

    /**
     * FastAPI에서 주가 업데이트 요청
     */
    public Mono<Void> updateStockPrice(String symbol) {
        return fastApiClient.post()
                .uri("/api/stock/{symbol}/update", symbol)
                .retrieve()
                .bodyToMono(Void.class)
                .timeout(Duration.ofSeconds(30))
                .onErrorComplete();
    }

    /**
     * FastAPI에서 AI 채팅
     */
    public Mono<String> chatWithAI(String question, Long userId, String conversationHistory) {
        Map<String, Object> request = new HashMap<>();
        request.put("question", question);
        request.put("user_id", userId);
        request.put("conversation_history", conversationHistory != null ? conversationHistory : "");

        return fastApiClient.post()
                .uri("/api/ai/chat")
                .bodyValue(request)
                .retrieve()
                .onStatus(HttpStatusCode::isError, response -> mapAiErrorResponse("/api/ai/chat", response))
                .bodyToMono(Map.class)
                .timeout(AI_TIMEOUT)
                .map(response -> {
                    Object value = response.get("response");
                    return value != null ? String.valueOf(value) : null;
                })
                .doOnSubscribe(s -> log.info("FastAPI AI 호출 시도 uri=/api/ai/chat"))
                .doOnSuccess(r -> log.info("FastAPI AI 호출 성공 uri=/api/ai/chat"))
                .onErrorMap(error -> mapAiError("/api/ai/chat", error));
    }

    /**
     * FastAPI에서 뉴스 분석
     */
    @SuppressWarnings("unchecked")
    public Mono<Map<String, Object>> analyzeNews(Long newsId) {
        return fastApiClient.post()
                .uri("/api/news/analyze/{newsId}", newsId)
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(Duration.ofSeconds(30))
                .cast(Map.class)
                .map(m -> (Map<String, Object>) m)
                .onErrorReturn(java.util.Collections.emptyMap());
    }

    /**
     * FastAPI에서 포트폴리오 AI 분석
     */
    @SuppressWarnings("unchecked")
    public Mono<Map<String, Object>> analyzePortfolio(Map<String, Object> request) {
        return postAiMap("/api/ai/analyze-portfolio", request);
    }

    /**
     * FastAPI에서 오늘의 시장 브리핑 생성
     */
    public Mono<String> generateMarketBriefing(String date, String marketSummary) {
        Map<String, Object> request = new HashMap<>();
        request.put("date", date);
        request.put("market_summary", marketSummary != null ? marketSummary : "");

        return postAiMap("/api/ai/market-briefing", request)
                .map(response -> {
                    Object value = response.get("briefing");
                    return value != null ? String.valueOf(value) : null;
                });
    }

    /**
     * FastAPI에서 유튜브 영상 AI 분석
     */
    public Mono<Map<String, Object>> analyzeYoutube(String channelName, String title, String sourceText) {
        Map<String, Object> request = new HashMap<>();
        request.put("channel_name", channelName != null ? channelName : "");
        request.put("title", title != null ? title : "");
        request.put("source_text", sourceText);

        return postAiMap("/api/ai/analyze-youtube", request);
    }

    @SuppressWarnings("unchecked")
    private Mono<Map<String, Object>> postAiMap(String uri, Object body) {
        log.info("FastAPI AI 호출 시도 uri={}", uri);
        return fastApiClient.post()
                .uri(uri)
                .bodyValue(body)
                .retrieve()
                .onStatus(HttpStatusCode::isError, response -> mapAiErrorResponse(uri, response))
                .bodyToMono(Map.class)
                .timeout(AI_TIMEOUT)
                .cast(Map.class)
                .map(m -> (Map<String, Object>) m)
                .doOnSuccess(r -> log.info("FastAPI AI 호출 성공 uri={}", uri))
                .onErrorMap(error -> mapAiError(uri, error));
    }

    private Mono<? extends Throwable> mapAiErrorResponse(
            String uri,
            org.springframework.web.reactive.function.client.ClientResponse response) {
        int status = response.statusCode().value();
        FastApiClientException.FailureKind kind = status >= 500
                ? FastApiClientException.FailureKind.HTTP_SERVER
                : FastApiClientException.FailureKind.HTTP_CLIENT;
        if (status == 408 || status == 504) {
            kind = FastApiClientException.FailureKind.TIMEOUT;
        }
        FastApiClientException.FailureKind finalKind = kind;
        return response.bodyToMono(String.class)
                .defaultIfEmpty("")
                .flatMap(body -> {
                    log.warn("FastAPI AI HTTP 오류 uri={} cause={} status={}", uri, finalKind, status);
                    return Mono.error(toAiClientException(status, finalKind));
                });
    }

    private Throwable mapAiError(String uri, Throwable error) {
        if (error instanceof FastApiClientException) {
            return error;
        }
        if (isConnectionFailure(error)) {
            log.warn("FastAPI AI 호출 실패 uri={} cause=CONNECTION status=503: {}", uri, rootMessage(error));
            return new FastApiClientException(
                    "AI 서비스에 연결할 수 없습니다.",
                    503,
                    FastApiClientException.FailureKind.CONNECTION,
                    error);
        }
        if (isTimeout(error)) {
            log.warn("FastAPI AI 호출 실패 uri={} cause=TIMEOUT status=504: {}", uri, rootMessage(error));
            return new FastApiClientException(
                    "AI 응답 시간이 초과되었습니다.",
                    504,
                    FastApiClientException.FailureKind.TIMEOUT,
                    error);
        }
        if (error instanceof WebClientResponseException webEx) {
            int status = webEx.getStatusCode().value();
            FastApiClientException mapped = toAiClientException(status, null);
            log.warn("FastAPI AI 호출 실패 uri={} {}", uri, mapped.describeForLog());
            return mapped;
        }
        if (error instanceof WebClientRequestException) {
            log.warn("FastAPI AI 호출 실패 uri={} cause=CONNECTION status=503: {}", uri, rootMessage(error));
            return new FastApiClientException(
                    "AI 서비스에 연결할 수 없습니다.",
                    503,
                    FastApiClientException.FailureKind.CONNECTION,
                    error);
        }
        log.warn("FastAPI AI 호출 실패 uri={} cause=UNKNOWN status=502: {}", uri, rootMessage(error));
        return new FastApiClientException(
                GENERIC_AI_ERROR,
                502,
                FastApiClientException.FailureKind.UNKNOWN,
                error);
    }

    private boolean isTimeout(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (isConnectTimeout(current)) {
                current = current.getCause();
                continue;
            }
            if (current instanceof TimeoutException) {
                return true;
            }
            String name = current.getClass().getSimpleName();
            if (name.contains("ReadTimeout") || name.contains("WriteTimeout") || name.equals("TimeoutException")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean isConnectionFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (isConnectTimeout(current)
                    || current instanceof java.net.ConnectException
                    || current instanceof java.net.UnknownHostException
                    || current instanceof java.net.NoRouteToHostException
                    || current instanceof java.nio.channels.ClosedChannelException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /** TCP 연결 단계 타임아웃은 응답 대기(TIMEOUT)가 아니라 연결 실패(CONNECTION)로 본다. */
    private boolean isConnectTimeout(Throwable error) {
        String name = error.getClass().getSimpleName();
        if (name.contains("ConnectTimeout") || name.contains("ConnectionTimeout")) {
            return true;
        }
        String message = error.getMessage();
        return message != null && message.toLowerCase().contains("connection timed out");
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        if (message == null || message.isBlank()) {
            return current.getClass().getSimpleName();
        }
        return message;
    }

    private FastApiClientException toAiClientException(int status, FastApiClientException.FailureKind kind) {
        FastApiClientException.FailureKind resolved = kind != null ? kind : FastApiClientException.FailureKind.HTTP_SERVER;
        if (status == 400 || status == 422) {
            return new FastApiClientException("요청 내용이 올바르지 않습니다.", status, FastApiClientException.FailureKind.HTTP_CLIENT);
        }
        if (status == 429) {
            return new FastApiClientException("AI 요청이 많아 잠시 후 다시 시도해주세요.", status, FastApiClientException.FailureKind.HTTP_CLIENT);
        }
        if (status == 408 || status == 504) {
            return new FastApiClientException("AI 응답 시간이 초과되었습니다.", status, FastApiClientException.FailureKind.TIMEOUT);
        }
        if (status == 503) {
            return new FastApiClientException(
                    "AI 서비스가 일시적으로 사용할 수 없습니다.",
                    status,
                    resolved == FastApiClientException.FailureKind.CONNECTION
                            ? FastApiClientException.FailureKind.CONNECTION
                            : FastApiClientException.FailureKind.HTTP_SERVER);
        }
        if (status >= 400 && status < 500) {
            return new FastApiClientException(GENERIC_AI_ERROR, status, FastApiClientException.FailureKind.HTTP_CLIENT);
        }
        return new FastApiClientException(GENERIC_AI_ERROR, status, FastApiClientException.FailureKind.HTTP_SERVER);
    }
}
