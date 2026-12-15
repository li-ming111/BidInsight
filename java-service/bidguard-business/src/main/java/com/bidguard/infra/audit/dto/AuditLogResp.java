package com.bidguard.infra.audit.dto;

import java.time.LocalDateTime;

public record AuditLogResp(
    Long id,
    Long userId,
    String username,
    String module,
    String action,
    String method,
    String uri,
    String ip,
    Long costMs,
    Integer success,
    String errorMsg,
    LocalDateTime createdAt
) {
}
