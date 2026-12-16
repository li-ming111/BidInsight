package com.bidguard.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.common.BizException;
import com.bidguard.auth.CurrentUser;
import com.bidguard.common.PageResp;
import com.bidguard.project.dto.ProjectCreateReq;
import com.bidguard.project.dto.ProjectResp;
import com.bidguard.project.dto.ProjectUpdateReq;
import com.bidguard.project.entity.BidProject;
import com.bidguard.project.mapper.ProjectMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProjectService {
    private final ProjectMapper projectMapper;

    public ProjectService(ProjectMapper projectMapper) {
        this.projectMapper = projectMapper;
    }

    public ProjectResp create(ProjectCreateReq req) {
        BidProject project = new BidProject();
        project.setProjectName(req.projectName());
        project.setTenderer(req.tenderer());
        project.setBidDeadline(req.bidDeadline());
        project.setDescription(req.description());
        project.setStatus(0);
        project.setCreatedBy(CurrentUser.id());
        projectMapper.insert(project);
        return toResp(projectMapper.selectById(project.getId()));
    }

    public ProjectResp update(Long projectId, ProjectUpdateReq req) {
        requireAccessible(projectId);
        BidProject project = new BidProject();
        project.setId(projectId);
        project.setProjectName(req.projectName());
        project.setTenderer(req.tenderer());
        project.setBidDeadline(req.bidDeadline());
        project.setDescription(req.description());
        projectMapper.updateById(project);
        return toResp(projectMapper.selectById(projectId));
    }

    public ProjectResp updateStatus(Long projectId, Integer status) {
        requireAccessible(projectId);
        BidProject project = new BidProject();
        project.setId(projectId);
        project.setStatus(status);
        projectMapper.updateById(project);
        return toResp(projectMapper.selectById(projectId));
    }

    public void delete(Long projectId) {
        requireAccessible(projectId);
        projectMapper.deleteById(projectId);
    }

    public ProjectResp get(Long projectId) {
        return toResp(requireAccessible(projectId));
    }

    public PageResp<ProjectResp> list(long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        Page<BidProject> p = projectMapper.selectPage(new Page<>(safePage, safeSize),
            new LambdaQueryWrapper<BidProject>()
                .eq(BidProject::getCreatedBy, CurrentUser.id())
                .orderByDesc(BidProject::getId));
        List<ProjectResp> records = p.getRecords().stream().map(this::toResp).toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }

    public BidProject requireAccessible(Long projectId) {
        BidProject project = projectMapper.selectById(projectId);
        if (project == null) {
            throw BizException.notFound("项目不存在");
        }
        boolean admin = CurrentUser.require().roles().contains("ADMIN");
        if (!admin && !project.getCreatedBy().equals(CurrentUser.id())) {
            throw BizException.forbidden("无权访问该项目");
        }
        return project;
    }

    private ProjectResp toResp(BidProject p) {
        return new ProjectResp(p.getId(), p.getProjectName(), p.getTenderer(), p.getBidDeadline(),
            p.getDescription(), p.getStatus(), p.getCreatedAt());
    }
}
