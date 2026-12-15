package com.bidguard.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.auth.dto.LoginLogResp;
import com.bidguard.auth.entity.LoginLog;
import com.bidguard.auth.mapper.LoginLogMapper;
import com.bidguard.common.PageResp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
public class LoginLogService {
    private final LoginLogMapper loginLogMapper;

    public LoginLogService(LoginLogMapper loginLogMapper) {
        this.loginLogMapper = loginLogMapper;
    }

    public void record(Long userId, String username, String ip, String userAgent, boolean success, String message) {
        try {
            LoginLog log = new LoginLog();
            log.setUserId(userId);
            log.setUsername(username);
            log.setIp(ip);
            log.setUserAgent(userAgent == null ? null
                : (userAgent.length() > 500 ? userAgent.substring(0, 500) : userAgent));
            log.setSuccess(success ? 1 : 0);
            log.setMessage(message);
            loginLogMapper.insert(log);
        } catch (Exception e) {
            log.warn("登录日志写入失败: {}", e.getMessage());
        }
    }

    public PageResp<LoginLogResp> page(long page, long size, String username, Integer success) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        Page<LoginLog> p = loginLogMapper.selectPage(new Page<>(safePage, safeSize),
            new LambdaQueryWrapper<LoginLog>()
                .like(username != null && !username.isBlank(), LoginLog::getUsername, username)
                .eq(success != null, LoginLog::getSuccess, success)
                .orderByDesc(LoginLog::getId));
        List<LoginLogResp> records = p.getRecords().stream()
            .map(l -> new LoginLogResp(l.getId(), l.getUserId(), l.getUsername(), l.getIp(), l.getUserAgent(),
                l.getSuccess(), l.getMessage(), l.getCreatedAt()))
            .toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }
}
