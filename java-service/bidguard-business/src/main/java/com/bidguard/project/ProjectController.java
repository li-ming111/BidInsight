package com.bidguard.project;

import com.bidguard.common.PageResp;
import com.bidguard.common.Result;
import com.bidguard.common.annotation.Idempotent;
import com.bidguard.infra.annotation.AuditLog;
import com.bidguard.project.dto.ProjectCreateReq;
import com.bidguard.project.dto.ProjectResp;
import com.bidguard.project.dto.ProjectStatsResp;
import com.bidguard.project.dto.ProjectStatusReq;
import com.bidguard.project.dto.ProjectUpdateReq;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects")
@PreAuthorize("isAuthenticated()")
public class ProjectController {
    private final ProjectService projectService;
    private final ProjectStatsService projectStatsService;

    public ProjectController(ProjectService projectService, ProjectStatsService projectStatsService) {
        this.projectService = projectService;
        this.projectStatsService = projectStatsService;
    }

    @PostMapping
    @AuditLog(module = "项目", action = "创建项目")
    @Idempotent(ttlSeconds = 3)
    public Result<ProjectResp> create(@Valid @RequestBody ProjectCreateReq req) {
        return Result.ok(projectService.create(req));
    }

    @GetMapping
    public Result<PageResp<ProjectResp>> list(@RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "10") long size) {
        return Result.ok(projectService.list(page, size));
    }

    @GetMapping("/{projectId}")
    public Result<ProjectResp> get(@PathVariable Long projectId) {
        return Result.ok(projectService.get(projectId));
    }

    @PutMapping("/{projectId}")
    @AuditLog(module = "项目", action = "更新项目")
    public Result<ProjectResp> update(@PathVariable Long projectId, @Valid @RequestBody ProjectUpdateReq req) {
        return Result.ok(projectService.update(projectId, req));
    }

    @PutMapping("/{projectId}/status")
    @AuditLog(module = "项目", action = "修改项目状态")
    public Result<ProjectResp> updateStatus(@PathVariable Long projectId, @Valid @RequestBody ProjectStatusReq req) {
        return Result.ok(projectService.updateStatus(projectId, req.status()));
    }

    @DeleteMapping("/{projectId}")
    @AuditLog(module = "项目", action = "删除项目")
    public Result<Void> delete(@PathVariable Long projectId) {
        projectService.delete(projectId);
        return Result.ok(null);
    }

    @GetMapping("/{projectId}/stats")
    public Result<ProjectStatsResp> stats(@PathVariable Long projectId) {
        return Result.ok(projectStatsService.stats(projectId));
    }
}
