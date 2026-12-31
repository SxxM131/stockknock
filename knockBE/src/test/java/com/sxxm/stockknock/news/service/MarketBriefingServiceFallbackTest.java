package com.sxxm.stockknock.news.service;

import com.sxxm.stockknock.ai.dto.AIResponseResult;
import com.sxxm.stockknock.ai.service.GPTClientService;
import com.sxxm.stockknock.common.exception.FastApiClientException;
import com.sxxm.stockknock.common.service.FastApiService;
import com.sxxm.stockknock.news.entity.BriefingStatus;
import com.sxxm.stockknock.news.entity.MarketBriefing;
import com.sxxm.stockknock.news.repository.MarketBriefingRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MarketBriefingServiceFallbackTest {

    @Mock
    private MarketBriefingRepository marketBriefingRepository;

    @Mock
    private FastApiService fastApiService;

    @Mock
    private GPTClientService gptClientService;

    @Mock
    private com.sxxm.stockknock.news.repository.NewsRepository news;

    @InjectMocks
    private MarketBriefingService marketBriefingService;

    @Test
    void connectionFailure_fallsBackToGptAndSavesSuccess() {
        when(marketBriefingRepository.findByUserIdAndDate(any(), any(LocalDate.class)))
                .thenReturn(Optional.empty());
        when(fastApiService.generateMarketBriefing(anyString(), any()))
                .thenReturn(Mono.error(new FastApiClientException(
                        "AI 서비스에 연결할 수 없습니다.",
                        503,
                        FastApiClientException.FailureKind.CONNECTION)));
        when(gptClientService.generateResponseAsync(anyString()))
                .thenReturn(Mono.just(AIResponseResult.success("코스피는 강보합이다.")));
        when(marketBriefingRepository.save(any(MarketBriefing.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        boolean generated = marketBriefingService.generateTodayGlobalBriefing();

        assertThat(generated).isTrue();
        verify(gptClientService).generateResponseAsync(anyString());
        ArgumentCaptor<MarketBriefing> captor = ArgumentCaptor.forClass(MarketBriefing.class);
        verify(marketBriefingRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(BriefingStatus.SUCCESS);
        assertThat(captor.getValue().getContent()).isEqualTo("코스피는 강보합이다.");
    }

    @Test
    void rateLimit_doesNotFallBackAndSavesFailed() {
        when(marketBriefingRepository.findByUserIdAndDate(any(), any(LocalDate.class)))
                .thenReturn(Optional.empty());
        when(fastApiService.generateMarketBriefing(anyString(), any()))
                .thenReturn(Mono.error(new FastApiClientException(
                        "AI 요청이 많아 잠시 후 다시 시도해주세요.",
                        429,
                        FastApiClientException.FailureKind.HTTP_CLIENT)));
        when(marketBriefingRepository.save(any(MarketBriefing.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        boolean generated = marketBriefingService.generateTodayGlobalBriefing();

        assertThat(generated).isFalse();
        verify(gptClientService, never()).generateResponseAsync(anyString());
        ArgumentCaptor<MarketBriefing> captor = ArgumentCaptor.forClass(MarketBriefing.class);
        verify(marketBriefingRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(BriefingStatus.FAILED);
        assertThat(captor.getValue().getContent()).isNull();
    }
}
