package com.bidguard.review;

import com.bidguard.common.PageResp;
import com.bidguard.common.Result;
import com.bidguard.infra.annotation.AuditLog;
import com.bidguard.review.dto.ReviewIssueBatchReviewReq;
import com.bidguard.review.dto.ReviewIssueResp;
import com.bidguard.review.dto.ReviewIssueReviewReq;
import com.bidguard.review.dto.ReviewStartReq;
import com.bidguard.review.dto.ReviewTaskResp;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api")
@PreAuthorize("isAuthenticated()")
public class ReviewController {
    private static final MediaType DOCX =
        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    private static final MediaType XLSX =
        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping("/projects/{projectId}/review")
    @AuditLog(module = "审查", action = "发起审查")
    public Result<Long> start(@PathVariable Long projectId, @Valid @RequestBody ReviewStartReq req) {
        return Result.ok(reviewService.start(projectId, req));
    }

    @GetMapping("/projects/{projectId}/review-tasks")
    public Result<PageResp<ReviewTaskResp>> tasks(@PathVariable Long projectId,
                                                  @RequestParam(defaultValue = "1") long page,
                                                  @RequestParam(defaultValue = "10") long size) {
        return Result.ok(reviewService.tasks(projectId, page, size));
    }

    @PostMapping("/review-tasks/{taskId}/retry")
    @AuditLog(module = "审查", action = "重试审查")
    public Result<Long> retry(@PathVariable Long taskId) {
        return Result.ok(reviewService.retry(taskId));
    }

    @PostMapping("/review-tasks/{taskId}/cancel")
    @AuditLog(module = "审查", action = "取消审查")
    public Result<Void> cancel(@PathVariable Long taskId) {
        reviewService.cancel(taskId);
        return Result.ok(null);
    }

    @GetMapping("/review-tasks/{taskId}")
    public Result<ReviewTaskResp> get(@PathVariable Long taskId) {
        return Result.ok(reviewService.get(taskId));
    }

    @GetMapping("/review-tasks/{taskId}/issues")
    public Result<List<ReviewIssueResp>> issues(@PathVariable Long taskId) {
        return Result.ok(reviewService.issues(taskId));
    }

    @PutMapping("/review-tasks/{taskId}/issues/{issueId}/review")
    @PreAuthorize("hasAnyRole('ADMIN','REVIEWER')")
    @AuditLog(module = "审查", action = "问题复核")
    public Result<ReviewIssueResp> reviewIssue(@PathVariable Long taskId, @PathVariable Long issueId,
                                               @Valid @RequestBody ReviewIssueReviewReq req) {
        return Result.ok(reviewService.reviewIssue(taskId, issueId, req));
    }

    @PutMapping("/review-tasks/{taskId}/issues/batch-review")
    @PreAuthorize("hasAnyRole('ADMIN','REVIEWER')")
    @AuditLog(module = "审查", action = "批量复核")
    public Result<Integer> batchReview(@PathVariable Long taskId,
                                       @Valid @RequestBody ReviewIssueBatchReviewReq req) {
        return Result.ok(reviewService.batchReview(taskId, req));
    }

    @GetMapping(value = "/review-tasks/{taskId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable Long taskId) {
        return reviewService.subscribe(taskId);
    }

    @GetMapping("/review-tasks/{taskId}/issues/export")
    public ResponseEntity<byte[]> exportIssues(@PathVariable Long taskId) {
        byte[] content = reviewService.exportIssues(taskId);
        return ResponseEntity.ok()
            .contentType(XLSX)
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename("review-issues-" + taskId + ".xlsx", StandardCharsets.UTF_8)
                    .build().toString())
            .body(content);
    }

    @GetMapping("/review-tasks/{taskId}/report")
    public ResponseEntity<byte[]> report(@PathVariable Long taskId) {
        ReviewService.ReviewReport report = reviewService.report(taskId);
        return ResponseEntity.ok()
            .contentType(DOCX)
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(report.fileName(), StandardCharsets.UTF_8).build().toString())
            .body(report.content());
    }
}
