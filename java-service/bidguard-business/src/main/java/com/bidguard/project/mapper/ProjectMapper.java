package com.bidguard.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bidguard.project.entity.BidProject;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ProjectMapper extends BaseMapper<BidProject> {
}
