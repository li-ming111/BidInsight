package com.bidguard.auth;

import com.bidguard.common.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class CurrentUser {
    private CurrentUser() {
    }

    public static LoginUser require() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw BizException.unauthorized("未登录");
        }
        return user;
    }

    public static Long id() {
        return require().id();
    }
}
