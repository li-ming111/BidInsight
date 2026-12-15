package com.bidguard.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserPasswordReq(
    @NotBlank @Size(min = 6, max = 64) String password
) {
}
