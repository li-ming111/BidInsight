package com.bidguard.dashboard.dto;

import java.util.List;
import java.util.Map;

public record DashboardResp(
    long projectCount,
    long documentCount,
    long taskCount,
    long issueCount,
    long userCount,
    Map<Integer, Long> severityDistribution,
    List<TrendPoint> trend,
    List<RuleCount> topRules
) {
    public record TrendPoint(String day, long count) {
    }

    public record RuleCount(String ruleCode, long count) {
    }
}
