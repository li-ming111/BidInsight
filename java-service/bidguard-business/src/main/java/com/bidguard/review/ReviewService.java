package com.bidguard.review;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.ai.PythonAiClient;
import com.bidguard.auth.CurrentUser;
import com.bidguard.common.BizException;
import com.bidguard.common.PageResp;
import com.bidguard.config.RabbitMQConfig;
import com.bidguard.document.DocumentService;
import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.bidguard.notify.NotificationService;
import com.bidguard.project.ProjectService;
import com.bidguard.project.entity.BidProject;
import com.bidguard.project.mapper.ProjectMapper;
import com.alibaba.excel.EasyExcel;
import com.bidguard.review.dto.InternalCallbackReq;
import com.bidguard.review.dto.ReviewIssueBatchReviewReq;
import com.bidguard.review.dto.ReviewIssueExcel;
import com.bidguard.review.dto.ReviewIssueResp;
import com.bidguard.review.dto.ReviewIssueReviewReq;
import com.bidguard.review.dto.ReviewStartReq;
import com.bidguard.review.dto.ReviewTaskResp;
import com.bidguard.review.entity.ReviewIssue;
import com.bidguard.review.entity.ReviewTask;
import com.bidguard.review.entity.RuleConfig;
import com.bidguard.review.mapper.ReviewIssueMapper;
import com.bidguard.review.mapper.ReviewTaskMapper;
import com.bidguard.review.mapper.RuleConfigMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.http.Method;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
    private final RuleConfigMapper ruleConfigMapper;
    private final DocumentMapper documentMapper;
    private final DocumentService documentService;
    private final ProjectService projectService;
    private final ProjectMapper projectMapper;
    private final NotificationService notificationService;
    private final RabbitTemplate rabbitTemplate;
    private final MinioClient minioClient;
    private final PythonAiClient pythonAiClient;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final String bucket;

    public ReviewService(ReviewTaskMapper taskMapper, ReviewIssueMapper issueMapper, RuleConfigMapper ruleConfigMapper,
                         DocumentMapper documentMapper, DocumentService documentService, ProjectService projectService,
                         ProjectMapper projectMapper, NotificationService notificationService,
                         RabbitTemplate rabbitTemplate, MinioClient minioClient, PythonAiClient pythonAiClient,
                         StringRedisTemplate redis, ObjectMapper objectMapper,
                         @Value("${bidguard.minio.bucket}") String bucket) {
        this.taskMapper = taskMapper;
        this.issueMapper = issueMapper;
        this.ruleConfigMapper = ruleConfigMapper;
        this.documentMapper = documentMapper;
        this.documentService = documentService;
        this.projectService = projectService;
        this.projectMapper = projectMapper;
        this.notificationService = notificationService;
        this.rabbitTemplate = rabbitTemplate;
        this.minioClient = minioClient;
        this.pythonAiClient = pythonAiClient;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.bucket = bucket;
    }

    public Long start(Long projectId, ReviewStartReq req) {
        BidProject project = projectService.requireAccessible(projectId);
        BidDocument doc = documentService.requireDocument(projectId, req.documentId());
        String lockKey = "lock:review:doc:" + req.documentId();
        Boolean locked = redis.opsForValue().setIfAbsent(lockKey, "1", Duration.ofSeconds(10));
        if (!Boolean.TRUE.equals(locked)) {
            throw BizException.conflict("该文档正在发起审查，请稍候");
        }
        try {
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
            sendReviewMessage(task, project, doc);
            log.info("审查任务已创建: taskId={}, documentId={}", task.getId(), doc.getId());
            return task.getId();
        } finally {
            redis.delete(lockKey);
        }
    }

    public void cancel(Long taskId) {
        ReviewTask task = requireTask(taskId);
        if (task.getStatus() == null || !RUNNING_STATUS.contains(task.getStatus())) {
            throw BizException.conflict("仅进行中的任务可以取消");
        }
        taskMapper.update(null, new LambdaUpdateWrapper<ReviewTask>()
            .eq(ReviewTask::getId, taskId)
            .set(ReviewTask::getStatus, 5)
            .set(ReviewTask::getFinishedAt, LocalDateTime.now()));
        log.info("审查任务已取消: taskId={}", taskId);
    }

    public int batchReview(Long taskId, ReviewIssueBatchReviewReq req) {
        ReviewTask task = requireTask(taskId);
        if (task.getStatus() == null || task.getStatus() != 3) {
            throw BizException.conflict("审查尚未完成，无法复核");
        }
        if (req.issueIds() == null || req.issueIds().isEmpty()) {
            throw BizException.badRequest("问题ID列表不能为空");
        }
        return issueMapper.update(null, new LambdaUpdateWrapper<ReviewIssue>()
            .eq(ReviewIssue::getTaskId, taskId)
            .in(ReviewIssue::getId, req.issueIds())
            .set(ReviewIssue::getReviewStatus, req.status())
            .set(ReviewIssue::getReviewRemark, req.remark())
            .set(ReviewIssue::getReviewedBy, CurrentUser.id())
            .set(ReviewIssue::getReviewedAt, LocalDateTime.now()));
    }

    private void sendReviewMessage(ReviewTask task, BidProject project, BidDocument doc) {
        Map<String, Object> message = new HashMap<>();
        message.put("taskId", task.getId());
        message.put("projectId", project.getId());
        message.put("documentId", doc.getId());
        message.put("fileName", doc.getFileName());
        message.put("objectPath", doc.getFilePath());
        message.put("presignedUrl", presignedUrl(doc.getFilePath()));
        message.put("rules", enabledRules(project));
        rabbitTemplate.convertAndSend(RabbitMQConfig.REVIEW_EXCHANGE, RabbitMQConfig.REVIEW_ROUTING_KEY, message);
    }

    public Long retry(Long taskId) {
        ReviewTask task = requireTask(taskId);
        if (task.getStatus() == null || task.getStatus() != 4) {
            throw BizException.conflict("仅失败的任务可以重试");
        }
        BidProject project = projectService.requireAccessible(task.getProjectId());
        BidDocument doc = documentMapper.selectById(task.getDocumentId());
        if (doc == null) {
            throw BizException.notFound("文档不存在");
        }
        taskMapper.update(null, new LambdaUpdateWrapper<ReviewTask>()
            .eq(ReviewTask::getId, taskId)
            .set(ReviewTask::getStatus, 0)
            .set(ReviewTask::getProgress, 0)
            .set(ReviewTask::getErrorMessage, null)
            .set(ReviewTask::getStartedAt, null)
            .set(ReviewTask::getFinishedAt, null));
        sendReviewMessage(task, project, doc);
        log.info("审查任务已重试: taskId={}", taskId);
        return taskId;
    }

    public PageResp<ReviewTaskResp> tasks(Long projectId, long page, long size) {
        projectService.requireAccessible(projectId);
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        Page<ReviewTask> p = taskMapper.selectPage(new Page<>(safePage, safeSize),
            new LambdaQueryWrapper<ReviewTask>()
                .eq(ReviewTask::getProjectId, projectId)
                .orderByDesc(ReviewTask::getId));
        List<ReviewTaskResp> records = p.getRecords().stream().map(this::toResp).toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }

    public ReviewTaskResp get(Long taskId) {
        return toResp(requireTask(taskId));
    }

    private ReviewTaskResp toResp(ReviewTask task) {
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
            .map(this::toResp)
            .toList();
    }

    public ReviewIssueResp reviewIssue(Long taskId, Long issueId, ReviewIssueReviewReq req) {
        ReviewTask task = requireTask(taskId);
        if (task.getStatus() == null || task.getStatus() != 3) {
            throw BizException.conflict("审查尚未完成，无法复核");
        }
        ReviewIssue issue = issueMapper.selectById(issueId);
        if (issue == null || !taskId.equals(issue.getTaskId())) {
            throw BizException.notFound("问题不存在");
        }
        issueMapper.update(null, new LambdaUpdateWrapper<ReviewIssue>()
            .eq(ReviewIssue::getId, issueId)
            .set(ReviewIssue::getReviewStatus, req.status())
            .set(ReviewIssue::getReviewRemark, req.remark())
            .set(ReviewIssue::getReviewedBy, CurrentUser.id())
            .set(ReviewIssue::getReviewedAt, LocalDateTime.now()));
        return toResp(issueMapper.selectById(issueId));
    }

    public byte[] exportIssues(Long taskId) {
        List<ReviewIssueResp> issues = issues(taskId);
        List<ReviewIssueExcel> rows = new ArrayList<>();
        int index = 1;
        for (ReviewIssueResp issue : issues) {
            ReviewIssueExcel row = new ReviewIssueExcel();
            row.setIndex(index++);
            row.setRuleCode(issue.ruleCode());
            row.setSeverity(severityText(issue.severity()));
            row.setChapter(issue.chapter());
            row.setPageNo(issue.pageNo());
            row.setContent(issue.content());
            row.setSuggestion(issue.suggestion());
            row.setLegalBasis(issue.legalBasis());
            row.setReviewStatus(reviewStatusText(issue.reviewStatus()));
            rows.add(row);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out, ReviewIssueExcel.class).sheet("问题清单").doWrite(rows);
        return out.toByteArray();
    }

    private String severityText(Integer severity) {
        if (severity == null) {
            return "";
        }
        return switch (severity) {
            case 1 -> "致命";
            case 2 -> "严重";
            case 3 -> "一般";
            default -> String.valueOf(severity);
        };
    }

    private String reviewStatusText(Integer reviewStatus) {
        if (reviewStatus == null) {
            return "待复核";
        }
        return switch (reviewStatus) {
            case 1 -> "已确认";
            case 2 -> "误报";
            default -> "待复核";
        };
    }

    private ReviewIssueResp toResp(ReviewIssue i) {
        return new ReviewIssueResp(i.getId(), i.getRuleCode(), i.getSeverity(), i.getChapter(),
            i.getPageNo(), i.getContent(), i.getSuggestion(), i.getLegalBasis(),
            i.getReviewStatus(), i.getReviewRemark(), i.getReviewedAt());
    }

    public ReviewReport report(Long taskId) {
        ReviewTask task = requireTask(taskId);
        if (task.getStatus() == null || task.getStatus() != 3) {
            throw BizException.conflict("审查尚未完成，无法生成报告");
        }
        BidProject project = projectService.requireAccessible(task.getProjectId());
        BidDocument doc = documentMapper.selectById(task.getDocumentId());
        Map<String, Object> payload = new HashMap<>();
        payload.put("task_id", taskId);
        payload.put("project_name", project.getProjectName());
        payload.put("file_name", doc == null ? null : doc.getFileName());
        payload.put("issues", issues(taskId).stream()
            .filter(i -> i.reviewStatus() == null || i.reviewStatus() != 2)
            .map(i -> {
            Map<String, Object> item = new HashMap<>();
            item.put("rule_code", i.ruleCode());
            item.put("severity", i.severity());
            item.put("chapter", i.chapter());
            item.put("page_no", i.pageNo());
            item.put("content", i.content());
            item.put("suggestion", i.suggestion());
            item.put("legal_basis", i.legalBasis());
            return item;
        }).toList());
        byte[] content;
        try {
            content = pythonAiClient.report(payload).block(Duration.ofSeconds(30));
        } catch (WebClientResponseException e) {
            throw BizException.internal("报告生成失败: HTTP " + e.getStatusCode().value());
        }
        if (content == null || content.length == 0) {
            throw BizException.internal("报告生成失败: 返回内容为空");
        }
        return new ReviewReport("review-report-" + taskId + ".docx", content);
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
            if (!issues.isEmpty()) {
                issueMapper.insertBatch(issues.stream().map(item -> {
                    ReviewIssue issue = new ReviewIssue();
                    issue.setTaskId(taskId);
                    issue.setRuleCode(item.ruleCode());
                    issue.setSeverity(item.severity());
                    issue.setChapter(item.chapter());
                    issue.setPageNo(item.pageNo());
                    issue.setContent(item.content());
                    issue.setSuggestion(item.suggestion());
                    issue.setLegalBasis(item.legalBasis());
                    return issue;
                }).toList());
            }
            update.setIssueCount(issues.size());
            update.setFatalCount((int) issues.stream()
                .filter(i -> i.severity() != null && i.severity() == 1)
                .count());
            update.setFinishedAt(LocalDateTime.now());
            syncDocument(task.getDocumentId(), req.pageCount());
            notifyReviewDone(task, issues.size());
        }
        if (next == 4) {
            update.setFinishedAt(LocalDateTime.now());
            notifyReviewFailed(task, req.errorMessage());
        }
        taskMapper.updateById(update);
        notifyProgress(update);
    }

    private void notifyReviewDone(ReviewTask task, int issueCount) {
        BidProject project = projectMapper.selectById(task.getProjectId());
        if (project == null) {
            return;
        }
        notificationService.create(project.getCreatedBy(), "审查完成",
            "项目「" + project.getProjectName() + "」审查完成，共发现 " + issueCount + " 个问题", 2, task.getId());
    }

    private void notifyReviewFailed(ReviewTask task, String errorMessage) {
        BidProject project = projectMapper.selectById(task.getProjectId());
        if (project == null) {
            return;
        }
        notificationService.create(project.getCreatedBy(), "审查失败",
            "项目「" + project.getProjectName() + "」审查失败：" + (errorMessage == null ? "未知错误" : errorMessage),
            3, task.getId());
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

    private List<Map<String, Object>> enabledRules(BidProject project) {
        List<RuleConfig> configs = ruleConfigMapper.selectList(new LambdaQueryWrapper<RuleConfig>()
            .eq(RuleConfig::getEnabled, 1)
            .orderByAsc(RuleConfig::getRuleType));
        return configs.stream().map(config -> {
            Map<String, Object> rule = new HashMap<>();
            rule.put("code", config.getRuleCode());
            Map<String, Object> params = parseConfig(config.getConfigJson());
            if ("PASSWORD_TIME".equals(config.getRuleCode()) && project.getBidDeadline() != null) {
                params.put("deadline", project.getBidDeadline().toString());
            }
            rule.put("config", params);
            return rule;
        }).toList();
    }

    private Map<String, Object> parseConfig(String json) {
        if (json == null || json.isBlank()) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("规则配置解析失败，使用默认参数: {}", e.getMessage());
            return new HashMap<>();
        }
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

    public record ReviewReport(String fileName, byte[] content) {
    }
}
