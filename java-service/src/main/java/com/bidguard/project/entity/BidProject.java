package com.bidguard.project.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bid_project")
public class BidProject {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String projectName;
    private String tenderer;
    private LocalDateTime bidDeadline;
    private Integer status;
    private String description;
    private Long createdBy;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
