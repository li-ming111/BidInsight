package com.bidguard.auth;

import com.bidguard.auth.dto.LoginLogResp;
import com.bidguard.auth.dto.OnlineUserResp;
import com.bidguard.common.PageResp;
import com.bidguard.common.Result;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class LoginAdminController {
    private final LoginLogService loginLogService;
    private final OnlineUserService onlineUserService;

    public LoginAdminController(LoginLogService loginLogService, OnlineUserService onlineUserService) {
        this.loginLogService = loginLogService;
        this.onlineUserService = onlineUserService;
    }

    @GetMapping("/login-logs")
    public Result<PageResp<LoginLogResp>> loginLogs(@RequestParam(defaultValue = "1") long page,
                                                    @RequestParam(defaultValue = "10") long size,
                                                    @RequestParam(required = false) String username,
                                                    @RequestParam(required = false) Integer success) {
        return Result.ok(loginLogService.page(page, size, username, success));
    }

    @GetMapping("/online-users")
    public Result<List<OnlineUserResp>> onlineUsers() {
        return Result.ok(onlineUserService.listOnline());
    }

    @PostMapping("/online-users/{userId}/kick")
    public Result<Void> kick(@PathVariable Long userId) {
        onlineUserService.kick(userId);
        return Result.ok(null);
    }
}
