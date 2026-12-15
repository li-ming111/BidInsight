package com.bidguard.review;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bidguard.common.BizException;
import com.bidguard.config.RabbitMQConfig;
import com.bidguard.document.DocumentService;
import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.bidguard.project.ProjectService;
import com.bidguard.review.dto.InternalCallbackReq;
import com.bidguard.review.dto.ReviewIssueResp;
import com.bidguard.review.dto.ReviewStartReq;
import com.bidguard.review.dto.ReviewTaskResp;
import com.bidguard.review.entity.ReviewIssue;
import com.bidguard.review.entity.ReviewTask;
import com.bidguard.review.mapper.ReviewIssueMapper;
import com.bidguard.review.mapper.ReviewTaskMapper;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.http.Method;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class ReviewService {
    private static final List<Integer> RUNNING_STATUS = List.of(0, 1, 2);
    private static final long SSE_TIMEOUT_MILLIS = 300_000L;

    private final Map<Long, SseEmitter> emitters = new ConcurrentHashMap<>();

    private final ReviewTaskMapper taskMapper;
    private final ReviewIssueMapper issueMapper;
    private final DocumentMapper documentMapper;
    private final DocumentService documentService;
    private final ProjectService projectService;
    private final RabbitTemplate rabbitTemplate;
    private final MinioClient minioClient;
    private final String bucket;

    public ReviewService(ReviewTaskMapper taskMapper, ReviewIssueMapper issueMapper, DocumentMapper documentMapper,
                         DocumentService documentService, ProjectService projectService,
                         RabbitTemplate rabbitTemplate, MinioClient minioClient,
                         @Value("${bidguard.minio.bucket}") String bucket) {
        this.taskMapper = taskMapper;
        this.issueMapper = issueMapper;
        this.documentMapper = documentMapper;
        this.documentService = documentService;
        this.projectService = projectService;
        this.rabbitTemplate = rabbitTemplate;
        this.minioClient = minioClient;
        this.bucket = bucket;
    }

    public Long start(Long projectId, ReviewStartReq req) {
        projectService.requireAccessible(projectId);
        BidDocument doc = documentService.requireDocument(projectId, req.documentId());
        Long running = taskMapper.selectCount(new LambdaQueryWrapper<ReviewTask>()
            .eq(ReviewTask::getDocumentId, req.documentId())
            .in(ReviewTask::getStatus, RUNNING_STATUS));
        if (running != null && running > 0) {
            throw BizException.conflict("该文档已有进行中的审查任务");
        }
        ReviewTask task = new ReviewTask();
        task.setProjectId(projectId);
        task.setDocumentId(req.documentId());
        task.setStatus(0);
        task.setProgress(0);
        task.setIssueCount(0);
        task.setFatalCount(0);
        taskMapper.insert(task);

        Map<String, Object> message = new HashMap<>();
        message.put("taskId", task.getId());
        message.put("projectId", projectId);
        message.put("documentId", doc.getId());
        message.put("fileName", doc.getFileName());
        message.put("objectPath", doc.getFilePath());
        message.put("presignedUrl", presignedUrl(doc.getFilePath()));
        message.put("rules", List.of());
        rabbitTemplate.convertAndSend(RabbitMQConfig.REVIEW_EXCHANGE, RabbitMQConfig.REVIEW_ROUTING_KEY, message);
        log.info("审查任务已创建: taskId={}, documentId={}", task.getId(), doc.getId());
        return task.getId();
    }

    public ReviewTaskResp get(Long taskId) {
        ReviewTask task = requireTask(taskId);
        return new ReviewTaskResp(task.getId(), task.getProjectId(), task.getDocumentId(), task.getStatus(),
            task.getProgress(), task.getIssueCount(), task.getFatalCount(), task.getErrorMessage(),
            task.getStartedAt(), task.getFinishedAt(), task.getCreatedAt());
    }

    public List<ReviewIssueResp> issues(Long taskId) {
        requireTask(taskId);
        return issueMapper.selectList(new LambdaQueryWrapper<ReviewIssue>()
                .eq(ReviewIssue::getTaskId, taskId)
                .orderByAsc(ReviewIssue::getSeverity)
                .orderByAsc(ReviewIssue::getPageNo))
            .stream()
            .map(i -> new ReviewIssueResp(i.getId(), i.getRuleCode(), i.getSeverity(), i.getChapter(),
                i.getPageNo(), i.getContent(), i.getSuggestion(), i.getLegalBasis()))
            .toList();
    }

    public void handleCallback(Long taskId, InternalCallbackReq req) {
        ReviewTask task = requireTask(taskId);
        int current = task.getStatus() == null ? 0 : task.getStatus();
        if (current >= 3) {
            return;
        }
        int next = statusOf(req.stage());
        if (next < current) {
            return;
        }
        int progress = Math.max(task.getProgress() == null ? 0 : task.getProgress(),
            req.progress() == null ? 0 : req.progress());

        ReviewTask update = new ReviewTask();
        update.setId(taskId);
        update.setStatus(next);
        update.setProgress(progress);
        if (req.errorMessage() != null) {
            update.setErrorMessage(req.errorMessage());
        }
        if (next == 1 && task.getStartedAt() == null) {
            update.setStartedAt(LocalDateTime.now());
        }
        if (next == 3) {
            List<InternalCallbackReq.InternalIssue> issues =
                req.issues() == null ? List.of() : req.issues();
            issueMapper.delete(new LambdaQueryWrapper<ReviewIssue>().eq(ReviewIssue::getTaskId, taskId));
            for (InternalCallbackReq.InternalIssue item : issues) {
                ReviewIssue issue = new ReviewIssue();
                issue.setTaskId(taskId);
                issue.setRuleCode(item.ruleCode());
                issue.setSeverity(item.severity());
                issue.setChapter(item.chapter());
                issue.setPageNo(item.pageNo());
                issue.setContent(item.content());
                issue.setSuggestion(item.suggestion());
                issue.setLegalBasis(item.legalBasis());
                issueMapper.insert(issue);
            }
            update.setIssueCount(issues.size());
            update.setFatalCount((int) issues.stream()
                .filter(i -> i.severity() != null && i.severity() == 1)
                .count());
            update.setFinishedAt(LocalDateTime.now());
            syncDocument(task.getDocumentId(), req.pageCount());
        }
        if (next == 4) {
            update.setFinishedAt(LocalDateTime.now());
        }
        taskMapper.updateById(update);
        notifyProgress(update);
    }

    public SseEmitter subscribe(Long taskId) {
        requireTask(taskId);
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);
        emitters.put(taskId, emitter);
        emitter.onCompletion(() -> emitters.remove(taskId));
        emitter.onTimeout(() -> emitters.remove(taskId));
        try {
            emitter.send(SseEmitter.event().name("progress").data(progressPayload(requireTask(taskId))));
        } catch (IOException e) {
            emitters.remove(taskId);
        }
        return emitter;
    }

    private void notifyProgress(ReviewTask task) {
        SseEmitter emitter = emitters.get(task.getId());
        if (emitter == null) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name("progress").data(progressPayload(task)));
            if (task.getStatus() != null && task.getStatus() >= 3) {
                emitter.send(SseEmitter.event().name("done").data("{}"));
                emitter.complete();
                emitters.remove(task.getId());
            }
        } catch (IOException e) {
            emitters.remove(task.getId());
        }
    }

    private Map<String, Object> progressPayload(ReviewTask task) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("taskId", task.getId());
        payload.put("status", task.getStatus());
        payload.put("progress", task.getProgress());
        return payload;
    }

    private void syncDocument(Long documentId, Integer pageCount) {
        BidDocument doc = new BidDocument();
        doc.setId(documentId);
        doc.setParseStatus(2);
        if (pageCount != null) {
            doc.setPageCount(pageCount);
        }
        documentMapper.updateById(doc);
    }

    private int statusOf(String stage) {
        return switch (stage == null ? "" : stage) {
            case "parsing" -> 1;
            case "parsed", "reviewing" -> 2;
            case "done" -> 3;
            case "failed" -> 4;
            default -> throw BizException.badRequest("未知回调阶段: " + stage);
        };
    }

    private ReviewTask requireTask(Long taskId) {
        ReviewTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw BizException.notFound("审查任务不存在");
        }
        return task;
    }

    private String presignedUrl(String objectPath) {
        try {
            return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                .method(Method.GET)
                .bucket(bucket)
                .object(objectPath)
                .expiry(1, TimeUnit.HOURS)
                .build());
        } catch (Exception e) {
            throw BizException.internal("生成文件下载地址失败: " + e.getMessage());
        }
    }
}
