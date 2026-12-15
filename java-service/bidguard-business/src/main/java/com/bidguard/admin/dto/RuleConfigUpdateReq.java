package com.bidguard.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record RuleConfigUpdateReq(
    @Min(1) @Max(3) Integer severity,
    String configJson,
    @Min(0) @Max(1) Integer enabled
) {
}
