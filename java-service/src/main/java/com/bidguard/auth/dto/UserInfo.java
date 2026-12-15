package com.bidguard.auth.dto;

import java.util.List;

public record UserInfo(
    Long id,
    String username,
    String nickname,
    List<String> roles
) {
}
