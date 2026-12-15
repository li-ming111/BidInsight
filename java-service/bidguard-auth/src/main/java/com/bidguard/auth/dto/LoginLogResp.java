package com.bidguard.auth.dto;

import java.time.LocalDateTime;

public record LoginLogResp(
    Long id,
    Long userId,
    String username,
    String ip,
    String userAgent,
    Integer success,
    String message,
    LocalDateTime createdAt
) {
}
