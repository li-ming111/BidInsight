package com.bidguard.project.dto;

import java.util.List;
import java.util.Map;

public record ProjectStatsResp(
    long taskCount,
    long doneCount,
    long issueCount,
    Map<Integer, Long> severityDistribution,
    List<RuleCount> ruleDistribution
) {
    public record RuleCount(String ruleCode, long count) {
    }
}
