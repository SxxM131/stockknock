package com.sxxm.stockknock.ai.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AIChatRequest {
    @NotBlank(message = "질문 내용이 필요합니다.")
    private String question;
    private String conversationType;
}

