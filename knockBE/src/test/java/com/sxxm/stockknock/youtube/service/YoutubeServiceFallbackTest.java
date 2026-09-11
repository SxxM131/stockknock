package com.sxxm.stockknock.youtube.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sxxm.stockknock.ai.dto.AIRequestOptions;
import com.sxxm.stockknock.ai.dto.AIResponseResult;
import com.sxxm.stockknock.ai.service.GPTClientService;
import com.sxxm.stockknock.common.exception.FastApiClientException;
import com.sxxm.stockknock.common.service.FastApiService;
import com.sxxm.stockknock.youtube.entity.VideoAnalysisStatus;
import com.sxxm.stockknock.youtube.entity.YoutubeChannel;
import com.sxxm.stockknock.youtube.entity.YoutubeVideo;
import com.sxxm.stockknock.youtube.entity.YoutubeVideoAnalysis;
import com.sxxm.stockknock.youtube.repository.YoutubeChannelRepository;
import com.sxxm.stockknock.youtube.repository.YoutubeVideoAnalysisRepository;
import com.sxxm.stockknock.youtube.repository.YoutubeVideoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class YoutubeServiceFallbackTest {

    @Mock
    private YoutubeChannelRepository channelRepository;
    @Mock
    private YoutubeVideoRepository videoRepository;
    @Mock
    private YoutubeVideoAnalysisRepository analysisRepository;
    @Mock
    private YoutubeTranscriptService transcriptService;
    @Mock
    private FastApiService fastApiService;
    @Mock
    private GPTClientService gptClientService;

    private YoutubeService youtubeService;

    @BeforeEach
    void setUp() {
        youtubeService = new YoutubeService(
                channelRepository,
                videoRepository,
                analysisRepository,
                transcriptService,
                fastApiService,
                gptClientService,
                new ObjectMapper());
    }

    @Test
    void connectionFailure_fallsBackToGptAndDoesNotStoreTranscript() {
        YoutubeChannel channel = YoutubeChannel.builder()
                .id(1L)
                .channelId("fallback-verify-channel")
                .channelName("fallback-verify")
                .build();
        YoutubeVideo video = YoutubeVideo.builder()
                .id(10L)
                .channel(channel)
                .videoId("fallback-verify-video")
                .title("테스트")
                .analysisStatus(VideoAnalysisStatus.PENDING)
                .build();

        when(channelRepository.findByChannelId(anyString())).thenReturn(Optional.of(channel));
        when(videoRepository.findByVideoId(anyString())).thenReturn(Optional.of(video));
        when(analysisRepository.findByVideoId(anyLong())).thenReturn(Optional.empty());
        when(videoRepository.save(any(YoutubeVideo.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(videoRepository.findByIdWithDetails(10L)).thenReturn(Optional.of(video));
        when(fastApiService.analyzeYoutube(anyString(), any(), anyString()))
                .thenReturn(Mono.error(new FastApiClientException(
                        "AI 서비스에 연결할 수 없습니다.",
                        503,
                        FastApiClientException.FailureKind.CONNECTION)));
        when(gptClientService.generateResponseAsync(anyString(), any(AIRequestOptions.class)))
                .thenReturn(Mono.just(AIResponseResult.success(
                        "{\"summary\":\"반도체 업황 회복\",\"key_stocks\":[\"005930\"],\"forecast_period\":\"중기\",\"sentiment\":\"positive\",\"ai_comment\":\"테스트\"}")));
        when(analysisRepository.save(any(YoutubeVideoAnalysis.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> result = youtubeService.analyzeFallbackVerifyFixture();

        verify(gptClientService).generateResponseAsync(anyString(), any(AIRequestOptions.class));
        verify(transcriptService, never()).extractSourceText(anyString());
        assertThat(result.get("transcriptStored")).isEqualTo(false);

        ArgumentCaptor<YoutubeVideoAnalysis> captor = ArgumentCaptor.forClass(YoutubeVideoAnalysis.class);
        verify(analysisRepository).save(captor.capture());
        YoutubeVideoAnalysis saved = captor.getValue();
        assertThat(saved.getSummary()).contains("반도체");
        assertThat(saved.getKeyStocks()).contains("005930");
    }

    @Test
    void rateLimit_doesNotFallBackToGpt() {
        YoutubeChannel channel = YoutubeChannel.builder()
                .id(1L)
                .channelId("fallback-verify-channel")
                .channelName("fallback-verify")
                .build();
        YoutubeVideo video = YoutubeVideo.builder()
                .id(10L)
                .channel(channel)
                .videoId("fallback-verify-video")
                .title("테스트")
                .analysisStatus(VideoAnalysisStatus.PENDING)
                .build();

        when(channelRepository.findByChannelId(anyString())).thenReturn(Optional.of(channel));
        when(videoRepository.findByVideoId(anyString())).thenReturn(Optional.of(video));
        when(analysisRepository.findByVideoId(anyLong())).thenReturn(Optional.empty());
        when(videoRepository.save(any(YoutubeVideo.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(videoRepository.findByIdWithDetails(10L)).thenReturn(Optional.of(video));
        when(fastApiService.analyzeYoutube(anyString(), any(), anyString()))
                .thenReturn(Mono.error(new FastApiClientException(
                        "AI 요청이 많아 잠시 후 다시 시도해주세요.",
                        429,
                        FastApiClientException.FailureKind.HTTP_CLIENT)));

        Map<String, Object> result = youtubeService.analyzeFallbackVerifyFixture();

        verify(gptClientService, never()).generateResponseAsync(anyString(), any(AIRequestOptions.class));
        assertThat(result.get("analysisStatus")).isEqualTo("FAILED");
        assertThat(result.get("transcriptStored")).isEqualTo(false);
        verify(analysisRepository, never()).save(any());
    }
}
