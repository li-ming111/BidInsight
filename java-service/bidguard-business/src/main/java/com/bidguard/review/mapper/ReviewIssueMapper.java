package com.bidguard.review.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bidguard.review.entity.ReviewIssue;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ReviewIssueMapper extends BaseMapper<ReviewIssue> {

    int insertBatch(@Param("list") List<ReviewIssue> issues);

    @Select("SELECT i.severity AS severity, COUNT(*) AS cnt FROM review_issue i "
        + "JOIN review_task t ON t.id = i.task_id WHERE t.project_id = #{projectId} GROUP BY i.severity")
    List<Map<String, Object>> countBySeverity(@Param("projectId") Long projectId);

    @Select("SELECT i.rule_code AS ruleCode, COUNT(*) AS cnt FROM review_issue i "
        + "JOIN review_task t ON t.id = i.task_id WHERE t.project_id = #{projectId} "
        + "GROUP BY i.rule_code ORDER BY cnt DESC")
    List<Map<String, Object>> countByRule(@Param("projectId") Long projectId);
}
