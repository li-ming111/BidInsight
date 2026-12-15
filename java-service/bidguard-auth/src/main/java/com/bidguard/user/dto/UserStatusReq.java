package com.bidguard.user.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record UserStatusReq(
    @NotNull @Min(0) @Max(1) Integer status
) {
}
