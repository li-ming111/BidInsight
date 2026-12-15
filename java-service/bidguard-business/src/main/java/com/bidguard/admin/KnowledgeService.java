package com.bidguard.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.bidguard.admin.dto.KnowledgeDocReq;
import com.bidguard.admin.dto.KnowledgeDocResp;
import com.bidguard.admin.entity.KnowledgeDoc;
import com.bidguard.admin.mapper.KnowledgeDocMapper;
import com.bidguard.ai.PythonAiClient;
import com.bidguard.common.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class KnowledgeService {
    private final KnowledgeDocMapper knowledgeDocMapper;
    private final PythonAiClient pythonAiClient;

    public KnowledgeService(KnowledgeDocMapper knowledgeDocMapper, PythonAiClient pythonAiClient) {
        this.knowledgeDocMapper = knowledgeDocMapper;
        this.pythonAiClient = pythonAiClient;
    }

    public List<KnowledgeDocResp> list() {
        return knowledgeDocMapper.selectList(new LambdaQueryWrapper<KnowledgeDoc>()
                .orderByDesc(KnowledgeDoc::getId))
            .stream()
            .map(this::toResp)
            .toList();
    }

    public KnowledgeDocResp create(KnowledgeDocReq req) {
        KnowledgeDoc doc = new KnowledgeDoc();
        doc.setTitle(req.title());
        doc.setDocType(req.docType());
        doc.setContent(req.content());
        doc.setChunkCount(0);
        doc.setStatus(0);
        knowledgeDocMapper.insert(doc);
        syncQuietly();
        return toResp(knowledgeDocMapper.selectById(doc.getId()));
    }

    public KnowledgeDocResp update(Long id, KnowledgeDocReq req) {
        requireDoc(id);
        KnowledgeDoc update = new KnowledgeDoc();
        update.setId(id);
        update.setTitle(req.title());
        update.setDocType(req.docType());
        update.setContent(req.content());
        update.setStatus(0);
        knowledgeDocMapper.updateById(update);
        syncQuietly();
        return toResp(knowledgeDocMapper.selectById(id));
    }

    public void delete(Long id) {
        requireDoc(id);
        knowledgeDocMapper.deleteById(id);
        syncQuietly();
    }

    @SuppressWarnings("unchecked")
    public int sync() {
        List<KnowledgeDoc> docs = knowledgeDocMapper.selectList(null);
        List<Map<String, Object>> payload = docs.stream().map(doc -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", doc.getId());
            item.put("title", doc.getTitle());
            item.put("content", doc.getContent());
            return item;
        }).toList();
        Map<String, Object> result = pythonAiClient.syncKnowledge(payload).block(Duration.ofSeconds(30));
        if (result == null || result.get("documents") == null) {
            throw BizException.internal("知识库同步失败: 返回内容为空");
        }
        int total = result.get("chunk_count") == null ? 0 : ((Number) result.get("chunk_count")).intValue();
        for (Map<String, Object> item : (List<Map<String, Object>>) result.get("documents")) {
            KnowledgeDoc update = new KnowledgeDoc();
            update.setId(((Number) item.get("id")).longValue());
            update.setChunkCount(((Number) item.get("chunk_count")).intValue());
            update.setStatus(1);
            knowledgeDocMapper.updateById(update);
        }
        return total;
    }

    private void syncQuietly() {
        try {
            sync();
        } catch (Exception e) {
            log.warn("知识库索引同步失败，标记为待重试: {}", e.getMessage());
            KnowledgeDoc update = new KnowledgeDoc();
            update.setStatus(2);
            knowledgeDocMapper.update(update, new LambdaUpdateWrapper<KnowledgeDoc>().isNotNull(KnowledgeDoc::getId));
        }
    }

    private KnowledgeDoc requireDoc(Long id) {
        KnowledgeDoc doc = knowledgeDocMapper.selectById(id);
        if (doc == null) {
            throw BizException.notFound("知识库文档不存在");
        }
        return doc;
    }

    private KnowledgeDocResp toResp(KnowledgeDoc doc) {
        return new KnowledgeDocResp(doc.getId(), doc.getTitle(), doc.getDocType(), doc.getChunkCount(),
            doc.getStatus(), doc.getCreatedAt());
    }
}
