package com.bidguard.document.dto;

import java.time.LocalDateTime;

public record DocumentResp(
    Long id,
    Long projectId,
    String fileName,
    Long fileSize,
    Integer pageCount,
    Integer version,
    Integer parseStatus,
    LocalDateTime createdAt
) {
}
