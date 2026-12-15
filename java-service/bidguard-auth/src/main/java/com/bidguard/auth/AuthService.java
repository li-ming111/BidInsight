package com.bidguard.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bidguard.auth.dto.ChangePasswordReq;
import com.bidguard.auth.dto.LoginReq;
import com.bidguard.auth.dto.LoginResp;
import com.bidguard.auth.dto.UserInfo;
import com.bidguard.common.BizException;
import com.bidguard.user.entity.SysUser;
import com.bidguard.user.mapper.RoleMapper;
import com.bidguard.user.mapper.UserMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

@Service
public class AuthService {
    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginLogService loginLogService;
    private final OnlineUserService onlineUserService;

    public AuthService(UserMapper userMapper, RoleMapper roleMapper, PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil, LoginLogService loginLogService, OnlineUserService onlineUserService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.loginLogService = loginLogService;
        this.onlineUserService = onlineUserService;
    }

    public LoginResp login(LoginReq req) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUsername, req.username()));
        if (user == null || user.getStatus() == null || user.getStatus() != 1
                || !passwordEncoder.matches(req.password(), user.getPassword())) {
            loginLogService.record(user == null ? null : user.getId(), req.username(),
                clientIp(), userAgent(), false, "用户名或密码错误");
            throw BizException.unauthorized("用户名或密码错误");
        }
        List<String> roles = roleMapper.findRoleCodes(user.getId());
        String token = jwtUtil.generate(user.getId(), user.getUsername(), roles);
        loginLogService.record(user.getId(), user.getUsername(), clientIp(), userAgent(), true, "登录成功");
        onlineUserService.markOnline(user.getId(), user.getUsername());
        return new LoginResp(token, "Bearer", jwtUtil.getExpireSeconds(),
            new UserInfo(user.getId(), user.getUsername(), user.getNickname(), roles));
    }

    private String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank() && !"unknown".equalsIgnoreCase(forwarded)) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return null;
    }

    private String userAgent() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getHeader("User-Agent");
        }
        return null;
    }

    public UserInfo me(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("用户不存在");
        }
        return new UserInfo(user.getId(), user.getUsername(), user.getNickname(), roleMapper.findRoleCodes(userId));
    }

    public void logout(Long userId) {
        if (userId != null) {
            onlineUserService.kick(userId);
        }
    }

    public void changePassword(Long userId, ChangePasswordReq req) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("用户不存在");
        }
        if (!passwordEncoder.matches(req.oldPassword(), user.getPassword())) {
            throw BizException.badRequest("原密码不正确");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(req.newPassword()));
        userMapper.updateById(update);
    }
}
