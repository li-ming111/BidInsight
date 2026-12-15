package com.bidguard.infra.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.common.PageResp;
import com.bidguard.infra.audit.dto.AuditLogResp;
import com.bidguard.infra.audit.entity.AuditLogEntity;
import com.bidguard.infra.audit.mapper.AuditLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
public class AuditLogService {
    private final AuditLogMapper auditLogMapper;

    public AuditLogService(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Async("auditExecutor")
    public void save(AuditLogEntity logEntity) {
        try {
            auditLogMapper.insert(logEntity);
        } catch (Exception e) {
            log.warn("审计日志写入失败: {}", e.getMessage());
        }
    }

    public PageResp<AuditLogResp> page(long page, long size, String keyword, String module) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        LambdaQueryWrapper<AuditLogEntity> wrapper = new LambdaQueryWrapper<AuditLogEntity>()
            .eq(module != null && !module.isBlank(), AuditLogEntity::getModule, module)
            .orderByDesc(AuditLogEntity::getId);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(AuditLogEntity::getUsername, keyword)
                .or().like(AuditLogEntity::getAction, keyword)
                .or().like(AuditLogEntity::getUri, keyword));
        }
        Page<AuditLogEntity> p = auditLogMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<AuditLogResp> records = p.getRecords().stream().map(this::toResp).toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }

    private AuditLogResp toResp(AuditLogEntity e) {
        return new AuditLogResp(e.getId(), e.getUserId(), e.getUsername(), e.getModule(), e.getAction(),
            e.getMethod(), e.getUri(), e.getIp(), e.getCostMs(), e.getSuccess(), e.getErrorMsg(), e.getCreatedAt());
    }
}
