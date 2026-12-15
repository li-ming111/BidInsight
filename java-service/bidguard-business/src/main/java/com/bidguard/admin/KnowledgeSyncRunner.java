package com.bidguard.admin;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class KnowledgeSyncRunner implements ApplicationRunner {
    private final KnowledgeService knowledgeService;

    public KnowledgeSyncRunner(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int chunks = knowledgeService.sync();
            log.info("知识库索引初始化完成: {} 个切片", chunks);
        } catch (Exception e) {
            log.warn("知识库索引初始化跳过（Python 服务未就绪）: {}", e.getMessage());
        }
    }
}
