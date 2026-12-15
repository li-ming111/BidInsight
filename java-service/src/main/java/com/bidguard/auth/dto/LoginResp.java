package com.bidguard.auth.dto;

public record LoginResp(
    String token,
    String tokenType,
    long expiresIn,
    UserInfo user
) {
}
