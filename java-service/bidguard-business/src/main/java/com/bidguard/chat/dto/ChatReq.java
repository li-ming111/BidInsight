package com.bidguard.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ChatReq(
    @NotNull(message = "sessionId 不能为空") Long sessionId,
    @NotBlank(message = "问题不能为空") String question,
    List<ChatMessage> history
) {
    public record ChatMessage(String role, String content) {
    }
}
