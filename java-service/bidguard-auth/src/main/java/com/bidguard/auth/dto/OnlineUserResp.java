package com.bidguard.auth.dto;

public record OnlineUserResp(
    Long userId,
    String username,
    Long lastActiveAt
) {
}
