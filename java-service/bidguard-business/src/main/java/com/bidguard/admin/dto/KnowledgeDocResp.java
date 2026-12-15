package com.bidguard.admin.dto;

import java.time.LocalDateTime;

public record KnowledgeDocResp(
    Long id,
    String title,
    Integer docType,
    Integer chunkCount,
    Integer status,
    LocalDateTime createdAt
) {
}
