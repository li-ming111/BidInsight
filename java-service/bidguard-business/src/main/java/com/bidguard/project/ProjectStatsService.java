package com.bidguard.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bidguard.project.dto.ProjectStatsResp;
import com.bidguard.review.entity.ReviewTask;
import com.bidguard.review.mapper.ReviewIssueMapper;
import com.bidguard.review.mapper.ReviewTaskMapper;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ProjectStatsService {
    private final ProjectService projectService;
    private final ReviewTaskMapper reviewTaskMapper;
    private final ReviewIssueMapper reviewIssueMapper;

    public ProjectStatsService(ProjectService projectService, ReviewTaskMapper reviewTaskMapper,
                               ReviewIssueMapper reviewIssueMapper) {
        this.projectService = projectService;
        this.reviewTaskMapper = reviewTaskMapper;
        this.reviewIssueMapper = reviewIssueMapper;
    }

    public ProjectStatsResp stats(Long projectId) {
        projectService.requireAccessible(projectId);
        long taskCount = reviewTaskMapper.selectCount(new LambdaQueryWrapper<ReviewTask>()
            .eq(ReviewTask::getProjectId, projectId));
        long doneCount = reviewTaskMapper.selectCount(new LambdaQueryWrapper<ReviewTask>()
            .eq(ReviewTask::getProjectId, projectId)
            .eq(ReviewTask::getStatus, 3));
        Map<Integer, Long> severity = new LinkedHashMap<>();
        long issueCount = 0;
        for (Map<String, Object> row : reviewIssueMapper.countBySeverity(projectId)) {
            int sev = ((Number) row.get("severity")).intValue();
            long cnt = ((Number) row.get("cnt")).longValue();
            severity.put(sev, cnt);
            issueCount += cnt;
        }
        List<ProjectStatsResp.RuleCount> rules = reviewIssueMapper.countByRule(projectId).stream()
            .map(row -> new ProjectStatsResp.RuleCount((String) row.get("ruleCode"),
                ((Number) row.get("cnt")).longValue()))
            .toList();
        return new ProjectStatsResp(taskCount, doneCount, issueCount, severity, rules);
    }
}
