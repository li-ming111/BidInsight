package com.bidguard.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UserCreateReq(
    @NotBlank @Size(max = 50) String username,
    @NotBlank @Size(min = 6, max = 64) String password,
    @Size(max = 50) String nickname,
    @Size(max = 100) String email,
    List<String> roles
) {
}
