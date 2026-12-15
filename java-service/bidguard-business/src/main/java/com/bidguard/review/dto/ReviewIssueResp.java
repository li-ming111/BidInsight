package com.bidguard.review.dto;

public record ReviewIssueResp(
    Long id,
    String ruleCode,
    Integer severity,
    String chapter,
    Integer pageNo,
    String content,
    String suggestion,
    String legalBasis
) {
}
