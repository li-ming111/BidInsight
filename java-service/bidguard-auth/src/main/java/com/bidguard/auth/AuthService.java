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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AuthService {
    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthService(UserMapper userMapper, RoleMapper roleMapper, PasswordEncoder passwordEncoder, JwtUtil jwtUtil) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    public LoginResp login(LoginReq req) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUsername, req.username()));
        if (user == null || user.getStatus() == null || user.getStatus() != 1
                || !passwordEncoder.matches(req.password(), user.getPassword())) {
            throw BizException.unauthorized("用户名或密码错误");
        }
        List<String> roles = roleMapper.findRoleCodes(user.getId());
        String token = jwtUtil.generate(user.getId(), user.getUsername(), roles);
        return new LoginResp(token, "Bearer", jwtUtil.getExpireSeconds(),
            new UserInfo(user.getId(), user.getUsername(), user.getNickname(), roles));
    }

    public UserInfo me(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("用户不存在");
        }
        return new UserInfo(user.getId(), user.getUsername(), user.getNickname(), roleMapper.findRoleCodes(userId));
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
