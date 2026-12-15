package com.bidguard.auth;

import com.bidguard.auth.dto.ChangePasswordReq;
import com.bidguard.auth.dto.LoginReq;
import com.bidguard.auth.dto.LoginResp;
import com.bidguard.auth.dto.UserInfo;
import com.bidguard.common.Result;
import com.bidguard.common.annotation.RateLimit;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @RateLimit(limit = 5, windowSeconds = 60, key = "login")
    public Result<LoginResp> login(@Valid @RequestBody LoginReq req) {
        return Result.ok(authService.login(req));
    }

    @GetMapping("/me")
    public Result<UserInfo> me() {
        return Result.ok(authService.me(CurrentUser.id()));
    }

    @PutMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordReq req) {
        authService.changePassword(CurrentUser.id(), req);
        return Result.ok(null);
    }

    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout(CurrentUser.id());
        return Result.ok(null);
    }
}
