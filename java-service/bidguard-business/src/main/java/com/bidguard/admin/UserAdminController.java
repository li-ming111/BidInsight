package com.bidguard.admin;

import com.bidguard.common.PageResp;
import com.bidguard.common.Result;
import com.bidguard.infra.annotation.AuditLog;
import com.bidguard.user.UserAdminService;
import com.bidguard.user.dto.UserCreateReq;
import com.bidguard.user.dto.UserPasswordReq;
import com.bidguard.user.dto.UserResp;
import com.bidguard.user.dto.UserStatusReq;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {
    private final UserAdminService userAdminService;

    public UserAdminController(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
    }

    @GetMapping
    public Result<PageResp<UserResp>> list(@RequestParam(defaultValue = "1") long page,
                                           @RequestParam(defaultValue = "10") long size,
                                           @RequestParam(required = false) String keyword) {
        return Result.ok(userAdminService.list(page, size, keyword));
    }

    @PostMapping
    @AuditLog(module = "用户", action = "创建用户")
    public Result<UserResp> create(@Valid @RequestBody UserCreateReq req) {
        return Result.ok(userAdminService.create(req));
    }

    @PutMapping("/{id}/status")
    @AuditLog(module = "用户", action = "启停用户")
    public Result<UserResp> updateStatus(@PathVariable Long id, @Valid @RequestBody UserStatusReq req) {
        return Result.ok(userAdminService.updateStatus(id, req.status()));
    }

    @PutMapping("/{id}/password")
    @AuditLog(module = "用户", action = "重置密码")
    public Result<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody UserPasswordReq req) {
        userAdminService.resetPassword(id, req.password());
        return Result.ok(null);
    }
}
