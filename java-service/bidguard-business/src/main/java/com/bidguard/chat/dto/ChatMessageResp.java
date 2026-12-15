package com.bidguard.chat.dto;

import java.time.LocalDateTime;

public record ChatMessageResp(
    Long id,
    String role,
    String content,
    String citations,
    LocalDateTime createdAt
) {
}
