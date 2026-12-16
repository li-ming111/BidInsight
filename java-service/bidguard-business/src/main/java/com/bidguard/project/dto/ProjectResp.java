package com.bidguard.project.dto;

import java.time.LocalDateTime;

public record ProjectResp(
    Long id,
    String projectName,
    String tenderer,
    LocalDateTime bidDeadline,
    String description,
    Integer status,
    LocalDateTime createdAt
) {
}
