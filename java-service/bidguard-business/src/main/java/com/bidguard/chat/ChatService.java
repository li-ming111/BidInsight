package com.bidguard.chat;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.ai.PythonAiClient;
import com.bidguard.auth.CurrentUser;
import com.bidguard.chat.dto.ChatMessageResp;
import com.bidguard.chat.dto.ChatReq;
import com.bidguard.chat.dto.ChatSessionCreateReq;
import com.bidguard.chat.dto.ChatSessionResp;
import com.bidguard.chat.entity.ChatMessage;
import com.bidguard.chat.entity.ChatSession;
import com.bidguard.chat.mapper.ChatMessageMapper;
import com.bidguard.chat.mapper.ChatSessionMapper;
import com.bidguard.common.BizException;
import com.bidguard.common.PageResp;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class ChatService {
    private static final long TIMEOUT_MILLIS = 60_000L;

    private final PythonAiClient pythonAiClient;
    private final ChatSessionMapper sessionMapper;
    private final ChatMessageMapper messageMapper;
    private final ObjectMapper objectMapper;

    public ChatService(PythonAiClient pythonAiClient, ChatSessionMapper sessionMapper, ChatMessageMapper messageMapper,
                       ObjectMapper objectMapper) {
        this.pythonAiClient = pythonAiClient;
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
    }

    public Long createSession(ChatSessionCreateReq req) {
        ChatSession session = new ChatSession();
        session.setUserId(CurrentUser.id());
        session.setProjectId(req == null ? null : req.projectId());
        String title = req == null ? null : req.title();
        session.setTitle(title == null || title.isBlank() ? "新对话" : title.trim());
        sessionMapper.insert(session);
        return session.getId();
    }

    public PageResp<ChatSessionResp> listSessions(Long projectId, long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        boolean admin = CurrentUser.require().roles().contains("ADMIN");
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<ChatSession>()
            .eq(!admin, ChatSession::getUserId, CurrentUser.id())
            .eq(projectId != null, ChatSession::getProjectId, projectId)
            .orderByDesc(ChatSession::getUpdatedAt)
            .orderByDesc(ChatSession::getId);
        Page<ChatSession> p = sessionMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<ChatSessionResp> records = p.getRecords().stream()
            .map(s -> new ChatSessionResp(s.getId(), s.getProjectId(), s.getTitle(), s.getCreatedAt(), s.getUpdatedAt()))
            .toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }

    public List<ChatMessageResp> messages(Long sessionId) {
        requireSession(sessionId);
        return messageMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getSessionId, sessionId)
                .orderByAsc(ChatMessage::getId))
            .stream()
            .map(m -> new ChatMessageResp(m.getId(), m.getRole(), m.getContent(), m.getCitations(), m.getCreatedAt()))
            .toList();
    }

    public void deleteSession(Long sessionId) {
        requireSession(sessionId);
        messageMapper.delete(new LambdaQueryWrapper<ChatMessage>().eq(ChatMessage::getSessionId, sessionId));
        sessionMapper.deleteById(sessionId);
    }

    public SseEmitter stream(ChatReq req) {
        requireSession(req.sessionId());
        SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
        String payload;
        try {
            Map<String, Object> message = new HashMap<>();
            message.put("question", req.question());
            message.put("session_id", req.sessionId());
            message.put("history", req.history() == null ? List.of() : req.history());
            payload = objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            emitter.completeWithError(e);
            return emitter;
        }
        saveMessage(req.sessionId(), "user", req.question(), null);
        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException e) {
            emitter.completeWithError(e);
            return emitter;
        }
        StringBuilder answer = new StringBuilder();
        String[] citations = new String[1];
        Disposable subscription = pythonAiClient.chatStream(payload).subscribe(
            event -> {
                try {
                    emitter.send(SseEmitter.event().name(event.event()).data(event.data()));
                } catch (IOException e) {
                    emitter.completeWithError(e);
                    return;
                }
                if ("answer".equals(event.event())) {
                    answer.append(deltaOf(event.data()));
                } else if ("done".equals(event.event())) {
                    citations[0] = citationsOf(event.data());
                }
            },
            error -> {
                log.warn("问答流式转发失败: {}", error.getMessage());
                emitter.completeWithError(error);
            },
            () -> {
                saveMessage(req.sessionId(), "assistant", answer.toString(), citations[0]);
                emitter.complete();
            }
        );
        emitter.onTimeout(subscription::dispose);
        emitter.onError(error -> subscription.dispose());
        emitter.onCompletion(subscription::dispose);
        return emitter;
    }

    private ChatSession requireSession(Long sessionId) {
        ChatSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw BizException.notFound("会话不存在");
        }
        boolean admin = CurrentUser.require().roles().contains("ADMIN");
        if (!admin && !session.getUserId().equals(CurrentUser.id())) {
            throw BizException.forbidden("无权访问该会话");
        }
        return session;
    }

    private void saveMessage(Long sessionId, String role, String content, String citations) {
        if ("assistant".equals(role) && (content == null || content.isBlank())) {
            return;
        }
        ChatMessage message = new ChatMessage();
        message.setSessionId(sessionId);
        message.setRole(role);
        message.setContent(content);
        message.setCitations(citations);
        messageMapper.insert(message);
        sessionMapper.update(null, new LambdaUpdateWrapper<ChatSession>()
            .eq(ChatSession::getId, sessionId)
            .set(ChatSession::getUpdatedAt, LocalDateTime.now()));
    }

    private String deltaOf(String data) {
        try {
            return objectMapper.readTree(data).path("delta").asText("");
        } catch (JsonProcessingException e) {
            return "";
        }
    }

    private String citationsOf(String data) {
        try {
            JsonNode node = objectMapper.readTree(data).get("citations");
            return node == null || node.isNull() ? null : node.toString();
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
