package com.bidguard.review;

import com.bidguard.ai.HmacSigner;
import com.bidguard.ai.PythonAiClient;
import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
            .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.data.token");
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
