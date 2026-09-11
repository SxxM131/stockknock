/**
 * AI 주식 분석가와의 대화형 질문 응답 API. 최근 5개 대화 기록 기반 문맥 유지.
 * Frontend → Spring → FastAPI(knockAI) → LLM 순으로 처리한다.
 */
package com.sxxm.stockknock.ai.controller;

import com.sxxm.stockknock.ai.dto.AIChatRequest;
import com.sxxm.stockknock.ai.dto.AIChatResponse;
import com.sxxm.stockknock.ai.entity.AIConversation;
import com.sxxm.stockknock.auth.entity.User;
import com.sxxm.stockknock.ai.repository.AIConversationRepository;
import com.sxxm.stockknock.auth.service.UserService;
import com.sxxm.stockknock.common.exception.FastApiClientException;
import com.sxxm.stockknock.common.service.FastApiService;
import com.sxxm.stockknock.common.util.JwtUtil;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/ai")
@CrossOrigin(origins = "http://localhost:3000")
public class AIController {

    private static final Logger log = LoggerFactory.getLogger(AIController.class);

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private UserService userService;

    @Autowired
    private AIConversationRepository conversationRepository;

    @Autowired
    private FastApiService fastApiService;

    @Autowired
    private com.sxxm.stockknock.ai.service.AIChatService aiChatService;

    @PostMapping("/chat")
    public ResponseEntity<AIChatResponse> chat(
            @RequestHeader("Authorization") String token,
            @Valid @RequestBody AIChatRequest request) {
        try {
            Long userId = jwtUtil.getUserIdFromToken(token.substring(7));
            User user = userService.getUserEntityById(userId);

            // 최근 대화 기록 가져오기 (문맥 유지)
            List<AIConversation> recentConversations = conversationRepository
                    .findByUserIdOrderByCreatedAtDesc(userId)
                    .stream()
                    .limit(5) // 최근 5개 대화만
                    .toList();

            // 대화 문맥 구성
            StringBuilder context = new StringBuilder();
            for (int i = recentConversations.size() - 1; i >= 0; i--) {
                AIConversation conv = recentConversations.get(i);
                context.append(conv.getRole()).append(": ").append(conv.getMessage()).append("\n");
            }

            String response = callKnockAi(request.getQuestion(), userId, context.toString());

            // FastAPI 실패 시에만 기존 GPT 직접 호출로 폴백
            if (response == null || response.isBlank()) {
                response = fallbackToGpt(request.getQuestion(), context.toString(), recentConversations.size());
            }

            if (response == null || response.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(AIChatResponse.builder()
                                .response("AI 서비스가 일시적으로 사용할 수 없습니다. 잠시 후 다시 시도해주세요.")
                                .conversationType(request.getConversationType())
                                .build());
            }

            // 대화 기록 저장 (사용자 질문)
            AIConversation userMessage = AIConversation.builder()
                    .user(user)
                    .role("user")
                    .message(request.getQuestion())
                    .build();
            conversationRepository.save(userMessage);

            // AI 응답 저장
            AIConversation aiMessage = AIConversation.builder()
                    .user(user)
                    .role("assistant")
                    .message(response)
                    .build();
            conversationRepository.save(aiMessage);

            AIChatResponse chatResponse = AIChatResponse.builder()
                    .response(response)
                    .conversationType(request.getConversationType())
                    .build();

            return ResponseEntity.ok(chatResponse);
        } catch (FastApiClientException e) {
            log.warn("AI 채팅 FastAPI 오류: status={}, message={}", e.getStatusCode(), e.getMessage());
            HttpStatus status = e.getStatusCode() == 429 ? HttpStatus.TOO_MANY_REQUESTS
                    : e.getStatusCode() == 400 || e.getStatusCode() == 422 ? HttpStatus.BAD_REQUEST
                    : HttpStatus.SERVICE_UNAVAILABLE;
            return ResponseEntity.status(status)
                    .body(AIChatResponse.builder()
                            .response(e.getMessage())
                            .conversationType(request.getConversationType())
                            .build());
        } catch (Exception e) {
            log.error("AI 채팅 처리 오류", e);
            return ResponseEntity.badRequest().build();
        }
    }

    private String callKnockAi(String question, Long userId, String conversationHistory) {
        try {
            return fastApiService.chatWithAI(question, userId, conversationHistory)
                    .block(Duration.ofSeconds(90));
        } catch (FastApiClientException e) {
            // 잘못된 요청/rate limit은 폴백하지 않고 그대로 반환한다.
            if (!e.shouldFallbackToGpt()) {
                throw e;
            }
            log.warn("FastAPI AI 채팅 실패, GPT 폴백 시도: {}", e.getMessage());
            return null;
        } catch (Exception e) {
            log.warn("FastAPI AI 채팅 실패, GPT 폴백 시도: {}", e.getMessage());
            return null;
        }
    }

    private String fallbackToGpt(String question, String context, int historyCount) {
        try {
            com.sxxm.stockknock.ai.dto.AIResponseResult result = aiChatService.answerQuestionWithContextAsync(
                    question,
                    context,
                    historyCount
            ).block(Duration.ofSeconds(90));

            if (result != null && result.isSuccess() && result.getContent() != null) {
                return result.getContent();
            }
            log.warn("GPT 폴백 실패: {}", result != null ? result.getErrorMessage() : "알 수 없는 오류");
        } catch (Exception e) {
            log.warn("GPT 폴백 예외: {}", e.getMessage());
        }
        return null;
    }
}
