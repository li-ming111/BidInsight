package com.bidguard.dashboard;

import com.bidguard.dashboard.dto.DashboardResp;
import com.bidguard.document.mapper.DocumentMapper;
import com.bidguard.project.mapper.ProjectMapper;
import com.bidguard.review.mapper.ReviewIssueMapper;
import com.bidguard.review.mapper.ReviewTaskMapper;
import com.bidguard.user.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class DashboardService {
    private final ProjectMapper projectMapper;
    private final DocumentMapper documentMapper;
    private final ReviewTaskMapper taskMapper;
    private final ReviewIssueMapper issueMapper;
    private final UserMapper userMapper;

    public DashboardService(ProjectMapper projectMapper, DocumentMapper documentMapper, ReviewTaskMapper taskMapper,
                            ReviewIssueMapper issueMapper, UserMapper userMapper) {
        this.projectMapper = projectMapper;
        this.documentMapper = documentMapper;
        this.taskMapper = taskMapper;
        this.issueMapper = issueMapper;
        this.userMapper = userMapper;
    }

    public DashboardResp overview(int days) {
        int safeDays = Math.min(Math.max(days, 1), 30);
        long projectCount = Objects.requireNonNullElse(projectMapper.selectCount(null), 0L);
        long documentCount = Objects.requireNonNullElse(documentMapper.selectCount(null), 0L);
        long taskCount = Objects.requireNonNullElse(taskMapper.selectCount(null), 0L);
        long issueCount = Objects.requireNonNullElse(issueMapper.selectCount(null), 0L);
        long userCount = Objects.requireNonNullElse(userMapper.selectCount(null), 0L);

        Map<Integer, Long> severity = new LinkedHashMap<>();
        for (Map<String, Object> row : issueMapper.countBySeverityGlobal()) {
            severity.put(((Number) row.get("severity")).intValue(), ((Number) row.get("cnt")).longValue());
        }

        LocalDateTime start = LocalDate.now().minusDays(safeDays - 1L).atStartOfDay();
        List<DashboardResp.TrendPoint> trend = issueMapper.countByDay(start).stream()
            .map(r -> new DashboardResp.TrendPoint(String.valueOf(r.get("day")),
                ((Number) r.get("cnt")).longValue()))
            .toList();
        List<DashboardResp.RuleCount> topRules = issueMapper.countByRuleGlobal().stream()
            .map(r -> new DashboardResp.RuleCount(String.valueOf(r.get("ruleCode")),
                ((Number) r.get("cnt")).longValue()))
            .toList();

        return new DashboardResp(projectCount, documentCount, taskCount, issueCount, userCount,
            severity, trend, topRules);
    }
}
