package com.bidguard.review.dto;

import java.time.LocalDateTime;

public record ReviewTaskResp(
    Long id,
    Long projectId,
    Long documentId,
    Integer status,
    Integer progress,
    Integer issueCount,
    Integer fatalCount,
    String errorMessage,
    LocalDateTime startedAt,
    LocalDateTime finishedAt,
    LocalDateTime createdAt
) {
}
