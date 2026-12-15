package com.bidguard.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ReviewIssueBatchReviewReq(
    @NotEmpty(message = "问题ID列表不能为空") List<Long> issueIds,
    @NotNull @Min(1) @Max(2) Integer status,
    @Size(max = 500) String remark
) {
}
