package com.bidguard.review;

import com.bidguard.ai.HmacSigner;
import com.bidguard.ai.PythonAiClient;
import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReviewFlowTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    DocumentMapper documentMapper;

    @Autowired
    HmacSigner hmacSigner;

    @MockitoBean
    PythonAiClient pythonAiClient;

    String token;

    @BeforeEach
    void login() throws Exception {
        token = login("admin", "admin123");
    }

    private String login(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void start_review_creates_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);

        mvc.perform(post("/api/projects/" + projectId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"documentId\":" + documentId + "}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isNumber());
    }

    @Test
    void start_review_rejects_running_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        startReview(projectId, documentId);

        mvc.perform(post("/api/projects/" + projectId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"documentId\":" + documentId + "}"))
            .andExpect(status().isConflict());
    }

    @Test
    void callback_is_idempotent() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        String done = "{\"task_id\":" + taskId + ",\"stage\":\"done\",\"progress\":100,\"page_count\":120,"
            + "\"issues\":[{\"rule_code\":\"PAGE_LIMIT\",\"severity\":1,\"chapter\":null,\"page_no\":120,"
            + "\"content\":\"页数超限\",\"suggestion\":\"压缩\",\"legal_basis\":null}]}";
        performCallback(taskId, done).andExpect(status().isOk());

        mvc.perform(get("/api/review-tasks/" + taskId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(3))
            .andExpect(jsonPath("$.data.issueCount").value(1))
            .andExpect(jsonPath("$.data.fatalCount").value(1));

        String parsing = "{\"task_id\":" + taskId + ",\"stage\":\"parsing\",\"progress\":10,\"issues\":[]}";
        performCallback(taskId, parsing).andExpect(status().isOk());

        mvc.perform(get("/api/review-tasks/" + taskId).header("Authorization", "Bearer " + token))
            .andExpect(jsonPath("$.data.status").value(3))
            .andExpect(jsonPath("$.data.progress").value(100))
            .andExpect(jsonPath("$.data.issueCount").value(1));
    }

    @Test
    void callback_done_twice_keeps_issues_stable() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        String done = "{\"task_id\":" + taskId + ",\"stage\":\"done\",\"progress\":100,\"page_count\":120,"
            + "\"issues\":[{\"rule_code\":\"PAGE_LIMIT\",\"severity\":1,\"chapter\":null,\"page_no\":120,"
            + "\"content\":\"页数超限\",\"suggestion\":\"压缩\",\"legal_basis\":null}]}";
        performCallback(taskId, done).andExpect(status().isOk());
        performCallback(taskId, done).andExpect(status().isOk());

        mvc.perform(get("/api/review-tasks/" + taskId + "/issues").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void report_returns_docx() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        String done = "{\"task_id\":" + taskId + ",\"stage\":\"done\",\"progress\":100,\"page_count\":120,"
            + "\"issues\":[{\"rule_code\":\"PAGE_LIMIT\",\"severity\":1,\"chapter\":null,\"page_no\":120,"
            + "\"content\":\"页数超限\",\"suggestion\":\"压缩\",\"legal_basis\":null}]}";
        performCallback(taskId, done).andExpect(status().isOk());

        byte[] docx = "fake-docx".getBytes(StandardCharsets.UTF_8);
        when(pythonAiClient.report(anyMap())).thenReturn(Mono.just(docx));

        mvc.perform(get("/api/review-tasks/" + taskId + "/report").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(
                MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document")))
            .andExpect(content().bytes(docx));
    }

    @Test
    void report_rejects_unfinished_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        mvc.perform(get("/api/review-tasks/" + taskId + "/report").header("Authorization", "Bearer " + token))
            .andExpect(status().isConflict());
    }

    @Test
    void callback_rejects_bad_signature() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        mvc.perform(post("/internal/review/" + taskId + "/callback")
                .header("X-Internal-Token", "bad-token")
                .header("X-Timestamp", String.valueOf(System.currentTimeMillis() / 1000))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"task_id\":" + taskId + ",\"stage\":\"done\",\"progress\":100,\"issues\":[]}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void review_issue_marks_status() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());
        long issueId = firstIssueId(taskId);

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/" + issueId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":2,\"remark\":\"页码误判\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.reviewStatus").value(2))
            .andExpect(jsonPath("$.data.reviewRemark").value("页码误判"))
            .andExpect(jsonPath("$.data.reviewedAt").isNotEmpty());

        mvc.perform(get("/api/review-tasks/" + taskId + "/issues").header("Authorization", "Bearer " + token))
            .andExpect(jsonPath("$.data[0].reviewStatus").value(2));
    }

    @Test
    void reviewer_role_can_review_issue() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());
        long issueId = firstIssueId(taskId);
        String reviewerToken = login("reviewer", "reviewer123");

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/" + issueId + "/review")
                .header("Authorization", "Bearer " + reviewerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":1}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.reviewStatus").value(1));
    }

    @Test
    void review_issue_rejects_invalid_status() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());
        long issueId = firstIssueId(taskId);

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/" + issueId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":3}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void review_issue_rejects_unfinished_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/1/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":1}"))
            .andExpect(status().isConflict());
    }

    @Test
    void review_issue_rejects_unknown_issue() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/999999/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":1}"))
            .andExpect(status().isNotFound());
    }

    @Test
    @SuppressWarnings("unchecked")
    void report_excludes_false_positive() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());
        long issueId = firstIssueId(taskId);

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/" + issueId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":2}"))
            .andExpect(status().isOk());

        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        when(pythonAiClient.report(anyMap()))
            .thenReturn(Mono.just("fake-docx".getBytes(StandardCharsets.UTF_8)));

        mvc.perform(get("/api/review-tasks/" + taskId + "/report").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());

        verify(pythonAiClient).report(captor.capture());
        List<Object> issues = (List<Object>) captor.getValue().get("issues");
        assertTrue(issues.isEmpty(), "误报问题不应进入报告");
    }

    @Test
    void tasks_list_returns_project_tasks() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        mvc.perform(get("/api/projects/" + projectId + "/review-tasks").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.records[0].id").value(taskId));
    }

    @Test
    void retry_resets_failed_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        String failed = "{\"task_id\":" + taskId + ",\"stage\":\"failed\",\"progress\":40,"
            + "\"error_message\":\"解析失败\",\"issues\":[]}";
        performCallback(taskId, failed).andExpect(status().isOk());

        mvc.perform(post("/api/review-tasks/" + taskId + "/retry").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").value(taskId));

        mvc.perform(get("/api/review-tasks/" + taskId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(0))
            .andExpect(jsonPath("$.data.progress").value(0));
    }

    @Test
    void retry_rejects_unfinished_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        mvc.perform(post("/api/review-tasks/" + taskId + "/retry").header("Authorization", "Bearer " + token))
            .andExpect(status().isConflict());
    }

    @Test
    void stats_counts_issues() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());

        mvc.perform(get("/api/projects/" + projectId + "/stats").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.taskCount").value(1))
            .andExpect(jsonPath("$.data.doneCount").value(1))
            .andExpect(jsonPath("$.data.issueCount").value(1))
            .andExpect(jsonPath("$.data.severityDistribution['1']").value(1))
            .andExpect(jsonPath("$.data.ruleDistribution[0].ruleCode").value("PAGE_LIMIT"));
    }

    @Test
    void cancel_marks_task_cancelled() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);

        mvc.perform(post("/api/review-tasks/" + taskId + "/cancel").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());

        mvc.perform(get("/api/review-tasks/" + taskId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(5));
    }

    @Test
    void cancel_rejects_finished_task() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());

        mvc.perform(post("/api/review-tasks/" + taskId + "/cancel").header("Authorization", "Bearer " + token))
            .andExpect(status().isConflict());
    }

    @Test
    void batch_review_updates_issues() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());
        long issueId = firstIssueId(taskId);

        mvc.perform(put("/api/review-tasks/" + taskId + "/issues/batch-review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"issueIds\":[" + issueId + "],\"status\":2,\"remark\":\"批量误报\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").value(1));

        mvc.perform(get("/api/review-tasks/" + taskId + "/issues").header("Authorization", "Bearer " + token))
            .andExpect(jsonPath("$.data[0].reviewStatus").value(2));
    }

    @Test
    void export_issues_returns_xlsx() throws Exception {
        long projectId = createProject();
        long documentId = createDocument(projectId);
        long taskId = startReview(projectId, documentId);
        performCallback(taskId, doneCallback(taskId)).andExpect(status().isOk());

        mvc.perform(get("/api/review-tasks/" + taskId + "/issues/export").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(
                MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")));
    }

    private String doneCallback(long taskId) {
        return "{\"task_id\":" + taskId + ",\"stage\":\"done\",\"progress\":100,\"page_count\":120,"
            + "\"issues\":[{\"rule_code\":\"PAGE_LIMIT\",\"severity\":1,\"chapter\":null,\"page_no\":120,"
            + "\"content\":\"页数超限\",\"suggestion\":\"压缩\",\"legal_basis\":null}]}";
    }

    private long firstIssueId(long taskId) throws Exception {
        String body = mvc.perform(get("/api/review-tasks/" + taskId + "/issues")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data[0].id")).longValue();
    }

    private long createProject() throws Exception {
        String body = mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"审查流程项目\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private long createDocument(long projectId) {
        BidDocument doc = new BidDocument();
        doc.setProjectId(projectId);
        doc.setFileName("投标文件.pdf");
        doc.setFilePath("projects/" + projectId + "/demo.pdf");
        doc.setFileHash((UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""));
        doc.setFileSize(1024L);
        doc.setVersion(1);
        doc.setParseStatus(0);
        documentMapper.insert(doc);
        return doc.getId();
    }

    private long startReview(long projectId, long documentId) throws Exception {
        String body = mvc.perform(post("/api/projects/" + projectId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"documentId\":" + documentId + "}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data")).longValue();
    }

    private ResultActions performCallback(long taskId, String json) throws Exception {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        long timestamp = System.currentTimeMillis() / 1000;
        String sign = hmacSigner.sign(body, timestamp);
        return mvc.perform(post("/internal/review/" + taskId + "/callback")
            .header("X-Internal-Token", sign)
            .header("X-Timestamp", String.valueOf(timestamp))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }
}
