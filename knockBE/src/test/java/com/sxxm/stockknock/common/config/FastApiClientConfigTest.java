package com.sxxm.stockknock.common.config;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.*;

class FastApiClientConfigTest {
    @Test
    void retriesReadinessButDoesNotReplayPaidRequest() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse().setResponseCode(502));
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("{\"status\":\"healthy\"}"));
            server.enqueue(new MockResponse().setResponseCode(503));
            var config = new FastApiClientConfig();
            ReflectionTestUtils.setField(config, "fastApiBaseUrl", server.url("/").toString());
            ReflectionTestUtils.setField(config, "internalToken", "test-token");
            var call = config.fastApiClient().post().uri("/api/ai/chat")
                    .bodyValue("{}").retrieve().toBodilessEntity();
            assertThatThrownBy(() -> call.block(Duration.ofSeconds(12)))
                    .isInstanceOf(WebClientResponseException.ServiceUnavailable.class);
            assertThat(server.getRequestCount()).isEqualTo(3);
            assertThat(server.takeRequest().getPath()).isEqualTo("/health");
            assertThat(server.takeRequest().getPath()).isEqualTo("/health");
            var post = server.takeRequest();
            assertThat(post.getMethod()).isEqualTo("POST");
            assertThat(post.getHeader("X-Internal-Token")).isEqualTo("test-token");
        }
    }
}
