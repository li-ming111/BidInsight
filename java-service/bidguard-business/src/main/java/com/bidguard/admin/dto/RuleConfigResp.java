package com.bidguard.admin.dto;

public record RuleConfigResp(
    Long id,
    String ruleCode,
    String ruleName,
    Integer ruleType,
    String configJson,
    Integer severity,
    Integer enabled
) {
}
