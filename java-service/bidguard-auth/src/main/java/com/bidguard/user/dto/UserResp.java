package com.bidguard.user.dto;

import java.time.LocalDateTime;
import java.util.List;

public record UserResp(
    Long id,
    String username,
    String nickname,
    String email,
    Integer status,
    List<String> roles,
    LocalDateTime createdAt
) {
}
