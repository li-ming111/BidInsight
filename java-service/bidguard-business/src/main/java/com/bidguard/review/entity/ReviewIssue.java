package com.bidguard.review.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("review_issue")
public class ReviewIssue {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private String ruleCode;
    private Integer severity;
    private String chapter;
    private Integer pageNo;
    private String content;
    private String suggestion;
    private String legalBasis;
    private Integer reviewStatus;
    private String reviewRemark;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
}
