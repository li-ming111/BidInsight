package com.bidguard.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewIssueReviewReq(
    @NotNull @Min(1) @Max(2) Integer status,
    @Size(max = 500) String remark
) {
}
