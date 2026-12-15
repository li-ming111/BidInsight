package com.bidguard.review.dto;

import java.time.LocalDateTime;

public record ReviewIssueResp(
    Long id,
    String ruleCode,
    Integer severity,
    String chapter,
    Integer pageNo,
    String content,
    String suggestion,
    String legalBasis,
    Integer reviewStatus,
    String reviewRemark,
    LocalDateTime reviewedAt
) {
}
