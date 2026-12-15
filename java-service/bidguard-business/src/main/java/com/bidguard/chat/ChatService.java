package com.bidguard.chat;

import com.bidguard.ai.PythonAiClient;
import com.bidguard.chat.dto.ChatReq;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class ChatService {
    private static final long TIMEOUT_MILLIS = 60_000L;

    private final PythonAiClient pythonAiClient;
    private final ObjectMapper objectMapper;

    public ChatService(PythonAiClient pythonAiClient, ObjectMapper objectMapper) {
        this.pythonAiClient = pythonAiClient;
        this.objectMapper = objectMapper;
    }

    public SseEmitter stream(ChatReq req) {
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
        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException e) {
            emitter.completeWithError(e);
            return emitter;
        }
        pythonAiClient.chatStream(payload).subscribe(
            chunk -> {
                try {
                    emitter.send(SseEmitter.event().data(chunk));
                } catch (IOException e) {
                    emitter.completeWithError(e);
                }
            },
            error -> {
                log.warn("问答流式转发失败: {}", error.getMessage());
                emitter.completeWithError(error);
            },
            emitter::complete
        );
        return emitter;
    }
}
