package com.bidguard.chat;

import com.bidguard.chat.dto.ChatMessageResp;
import com.bidguard.chat.dto.ChatReq;
import com.bidguard.chat.dto.ChatSessionCreateReq;
import com.bidguard.chat.dto.ChatSessionResp;
import com.bidguard.common.PageResp;
import com.bidguard.common.Result;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
@PreAuthorize("isAuthenticated()")
public class ChatController {
    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/sessions")
    public Result<Long> createSession(@RequestBody(required = false) ChatSessionCreateReq req) {
        return Result.ok(chatService.createSession(req));
    }

    @GetMapping("/sessions")
    public Result<PageResp<ChatSessionResp>> listSessions(@RequestParam(required = false) Long projectId,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "10") long size) {
        return Result.ok(chatService.listSessions(projectId, page, size));
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<ChatMessageResp>> messages(@PathVariable Long sessionId) {
        return Result.ok(chatService.messages(sessionId));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(@PathVariable Long sessionId) {
        chatService.deleteSession(sessionId);
        return Result.ok(null);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatReq req) {
        return chatService.stream(req);
    }
}
