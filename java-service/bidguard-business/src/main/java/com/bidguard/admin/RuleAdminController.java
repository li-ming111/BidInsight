package com.bidguard.admin;

import com.bidguard.admin.dto.RuleConfigResp;
import com.bidguard.admin.dto.RuleConfigUpdateReq;
import com.bidguard.common.Result;
import com.bidguard.infra.annotation.AuditLog;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/rules")
@PreAuthorize("hasRole('ADMIN')")
public class RuleAdminController {
    private final RuleAdminService ruleAdminService;

    public RuleAdminController(RuleAdminService ruleAdminService) {
        this.ruleAdminService = ruleAdminService;
    }

    @GetMapping
    public Result<List<RuleConfigResp>> list() {
        return Result.ok(ruleAdminService.list());
    }

    @PutMapping("/{id}")
    @AuditLog(module = "规则", action = "更新规则")
    public Result<RuleConfigResp> update(@PathVariable Long id, @Valid @RequestBody RuleConfigUpdateReq req) {
        return Result.ok(ruleAdminService.update(id, req));
    }
}
