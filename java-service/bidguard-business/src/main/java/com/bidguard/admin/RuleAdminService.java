package com.bidguard.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bidguard.admin.dto.RuleConfigResp;
import com.bidguard.admin.dto.RuleConfigUpdateReq;
import com.bidguard.common.BizException;
import com.bidguard.review.entity.RuleConfig;
import com.bidguard.review.mapper.RuleConfigMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RuleAdminService {
    private final RuleConfigMapper ruleConfigMapper;
    private final ObjectMapper objectMapper;

    public RuleAdminService(RuleConfigMapper ruleConfigMapper, ObjectMapper objectMapper) {
        this.ruleConfigMapper = ruleConfigMapper;
        this.objectMapper = objectMapper;
    }

    public List<RuleConfigResp> list() {
        return ruleConfigMapper.selectList(new LambdaQueryWrapper<RuleConfig>()
                .orderByAsc(RuleConfig::getRuleType))
            .stream()
            .map(this::toResp)
            .toList();
    }

    public RuleConfigResp update(Long id, RuleConfigUpdateReq req) {
        if (ruleConfigMapper.selectById(id) == null) {
            throw BizException.notFound("规则不存在");
        }
        if (req.configJson() != null && !req.configJson().isBlank()) {
            try {
                objectMapper.readTree(req.configJson());
            } catch (Exception e) {
                throw BizException.badRequest("configJson 不是合法 JSON");
            }
        }
        RuleConfig update = new RuleConfig();
        update.setId(id);
        update.setSeverity(req.severity());
        update.setConfigJson(req.configJson());
        update.setEnabled(req.enabled());
        ruleConfigMapper.updateById(update);
        return toResp(ruleConfigMapper.selectById(id));
    }

    private RuleConfigResp toResp(RuleConfig config) {
        return new RuleConfigResp(config.getId(), config.getRuleCode(), config.getRuleName(), config.getRuleType(),
            config.getConfigJson(), config.getSeverity(), config.getEnabled());
    }
}
