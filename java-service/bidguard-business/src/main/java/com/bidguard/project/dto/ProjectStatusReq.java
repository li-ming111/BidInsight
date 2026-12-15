package com.bidguard.project.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ProjectStatusReq(
    @NotNull(message = "状态不能为空") @Min(0) @Max(2) Integer status
) {
}
