package com.bidguard.review.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record InternalCallbackReq(
    @JsonProperty("task_id") Long taskId,
    String stage,
    Integer progress,
    @JsonProperty("error_message") String errorMessage,
    @JsonProperty("page_count") Integer pageCount,
    List<InternalIssue> issues
) {
    public record InternalIssue(
        @JsonProperty("rule_code") String ruleCode,
        Integer severity,
        String chapter,
        @JsonProperty("page_no") Integer pageNo,
        String content,
        String suggestion,
        @JsonProperty("legal_basis") String legalBasis
    ) {
    }
}
