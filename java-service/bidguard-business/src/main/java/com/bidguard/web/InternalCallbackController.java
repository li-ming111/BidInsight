package com.bidguard.web;

import com.bidguard.ai.HmacSigner;
import com.bidguard.common.BizException;
import com.bidguard.common.Result;
import com.bidguard.review.ReviewService;
import com.bidguard.review.dto.InternalCallbackReq;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/internal/review")
public class InternalCallbackController {
    private static final long MAX_SKEW_SECONDS = 300;

    private final ReviewService reviewService;
    private final HmacSigner hmacSigner;
    private final ObjectMapper objectMapper;

    public InternalCallbackController(ReviewService reviewService, HmacSigner hmacSigner, ObjectMapper objectMapper) {
        this.reviewService = reviewService;
        this.hmacSigner = hmacSigner;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/{taskId}/callback")
    public Result<Void> callback(@PathVariable Long taskId,
                                 @RequestHeader(value = "X-Internal-Token", required = false) String token,
                                 @RequestHeader(value = "X-Timestamp", required = false) String rawTimestamp,
                                 @RequestBody byte[] body) throws Exception {
        long timestamp;
        try {
            timestamp = Long.parseLong(rawTimestamp == null ? "0" : rawTimestamp);
        } catch (NumberFormatException e) {
            throw BizException.unauthorized("时间戳非法");
        }
        if (!hmacSigner.verify(token, body, timestamp, Instant.now().getEpochSecond(), MAX_SKEW_SECONDS)) {
            throw BizException.unauthorized("内部签名校验失败");
        }
        InternalCallbackReq req;
        try {
            req = objectMapper.readValue(body, InternalCallbackReq.class);
        } catch (JsonProcessingException e) {
            throw BizException.badRequest("回调报文格式错误");
        }
        reviewService.handleCallback(taskId, req);
        return Result.ok(null);
    }
}
