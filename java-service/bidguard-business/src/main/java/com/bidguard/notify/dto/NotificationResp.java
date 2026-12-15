package com.bidguard.notify.dto;

import java.time.LocalDateTime;

public record NotificationResp(
    Long id,
    String title,
    String content,
    Integer type,
    Long bizId,
    Integer readFlag,
    LocalDateTime createdAt
) {
}
