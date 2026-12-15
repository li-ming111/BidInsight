package com.bidguard.user;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.auth.CurrentUser;
import com.bidguard.common.BizException;
import com.bidguard.common.PageResp;
import com.bidguard.user.dto.UserCreateReq;
import com.bidguard.user.dto.UserResp;
import com.bidguard.user.entity.SysUser;
import com.bidguard.user.mapper.RoleMapper;
import com.bidguard.user.mapper.UserMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class UserAdminService {
    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;

    public UserAdminService(UserMapper userMapper, RoleMapper roleMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
    }

    public PageResp<UserResp> list(long page, long size, String keyword) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>().orderByDesc(SysUser::getId);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(SysUser::getUsername, keyword).or().like(SysUser::getNickname, keyword));
        }
        Page<SysUser> p = userMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<UserResp> records = p.getRecords().stream().map(this::toResp).toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }

    public UserResp create(UserCreateReq req) {
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUsername, req.username()));
        if (exists != null && exists > 0) {
            throw BizException.conflict("用户名已存在");
        }
        List<Long> roleIds = resolveRoleIds(req.roles());
        SysUser user = new SysUser();
        user.setUsername(req.username());
        user.setPassword(passwordEncoder.encode(req.password()));
        user.setNickname(req.nickname());
        user.setEmail(req.email());
        user.setStatus(1);
        userMapper.insert(user);
        for (Long roleId : roleIds) {
            roleMapper.insertUserRole(user.getId(), roleId);
        }
        return toResp(userMapper.selectById(user.getId()));
    }

    public UserResp updateStatus(Long id, Integer status) {
        requireUser(id);
        if (id.equals(CurrentUser.id()) && status == 0) {
            throw BizException.conflict("不能禁用当前登录账号");
        }
        SysUser update = new SysUser();
        update.setId(id);
        update.setStatus(status);
        userMapper.updateById(update);
        return toResp(userMapper.selectById(id));
    }

    public void resetPassword(Long id, String password) {
        requireUser(id);
        SysUser update = new SysUser();
        update.setId(id);
        update.setPassword(passwordEncoder.encode(password));
        userMapper.updateById(update);
    }

    private List<Long> resolveRoleIds(List<String> roles) {
        List<String> codes = roles == null || roles.isEmpty() ? List.of("USER") : roles;
        List<Long> ids = new ArrayList<>();
        for (String code : codes) {
            Long roleId = roleMapper.findRoleIdByCode(code);
            if (roleId == null) {
                throw BizException.badRequest("角色不存在: " + code);
            }
            ids.add(roleId);
        }
        return ids;
    }

    private SysUser requireUser(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        return user;
    }

    private UserResp toResp(SysUser user) {
        return new UserResp(user.getId(), user.getUsername(), user.getNickname(), user.getEmail(),
            user.getStatus(), roleMapper.findRoleCodes(user.getId()), user.getCreatedAt());
    }
}
