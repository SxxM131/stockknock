package com.sxxm.stockknock.common.config;

/**
 * FastAPI 클라이언트 설정
 * 
 * 역할:
 * - WebClient Bean 생성 (FastAPI 통신용)
 * - FastAPI 서버 URL 설정
 * - 비동기 HTTP 클라이언트 구성
 */
import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

@Configuration
public class FastApiClientConfig {

    @Value("${fastapi.base-url:http://localhost:8000}")
    private String fastApiBaseUrl;

    @Value("${INTERNAL_API_TOKEN:}")
    private String internalToken;

    private record Health(String status) {}

    @Bean
    public WebClient fastApiClient() {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5000)
                .responseTimeout(Duration.ofSeconds(90));

        ExchangeStrategies strategies = ExchangeStrategies.builder()
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(2 * 1024 * 1024))
                .build();

        // Retry only the read-only health probe, never the billable POST.
        WebClient probe = WebClient.builder().baseUrl(fastApiBaseUrl).build();
        return WebClient.builder()
                .filter((request, next) -> {
                    if (!request.url().getPath().startsWith("/api/ai/")) {
                        return next.exchange(request);
                    }
                    return probe.get().uri("/health").retrieve()
                            .bodyToMono(Health.class)
                            .filter(body -> "healthy".equals(body.status()))
                            .switchIfEmpty(Mono.error(new IllegalStateException("FastAPI not ready")))
                            .timeout(Duration.ofSeconds(10))
                            .retryWhen(Retry.fixedDelay(19, Duration.ofSeconds(3)))
                            .timeout(Duration.ofSeconds(60))
                            .then(Mono.defer(() -> next.exchange(request)));
                })
                .baseUrl(fastApiBaseUrl)
                .defaultHeader("X-Internal-Token", internalToken)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .exchangeStrategies(strategies)
                .build();
    }
}
