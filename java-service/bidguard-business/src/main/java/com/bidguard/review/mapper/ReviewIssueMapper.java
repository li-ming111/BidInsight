package com.bidguard.review.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bidguard.review.entity.ReviewIssue;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ReviewIssueMapper extends BaseMapper<ReviewIssue> {

    int insertBatch(@Param("list") List<ReviewIssue> issues);
}
