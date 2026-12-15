package com.bidguard.document.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bid_document")
public class BidDocument {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String fileName;
    private String filePath;
    private String fileHash;
    private Long fileSize;
    private Integer pageCount;
    private Integer version;
    private Integer parseStatus;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
