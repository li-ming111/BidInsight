package com.bidguard.chat.dto;

import java.time.LocalDateTime;

public record ChatSessionResp(
    Long id,
    Long projectId,
    String title,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {
}
