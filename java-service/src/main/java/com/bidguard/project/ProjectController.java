package com.bidguard.project;

import com.bidguard.common.PageResp;
import com.bidguard.common.Result;
import com.bidguard.project.dto.ProjectCreateReq;
import com.bidguard.project.dto.ProjectResp;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects")
@PreAuthorize("isAuthenticated()")
public class ProjectController {
    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    public Result<ProjectResp> create(@Valid @RequestBody ProjectCreateReq req) {
        return Result.ok(projectService.create(req));
    }

    @GetMapping
    public Result<PageResp<ProjectResp>> list(@RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "10") long size) {
        return Result.ok(projectService.list(page, size));
    }
}
