package com.bidguard.chat;

import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChatSseTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    DocumentMapper documentMapper;

    String token;

    @BeforeEach
    void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
            .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.data.token");
    }

    @Test
    void chat_stream_returns_sse() throws Exception {
        long sessionId = createSession();
        mvc.perform(post("/api/chat/stream").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sessionId\":" + sessionId + ",\"question\":\"第3章为什么不合格\"}"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
    }

    @Test
    void chat_stream_rejects_unknown_session() throws Exception {
        mvc.perform(post("/api/chat/stream").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sessionId\":99999999,\"question\":\"你好\"}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void list_sessions_returns_created() throws Exception {
        long sessionId = createSession();
        mvc.perform(get("/api/chat/sessions?page=1&size=10").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records[?(@.id == " + sessionId + ")]").isNotEmpty());
    }

    @Test
    void messages_empty_for_new_session() throws Exception {
        long sessionId = createSession();
        mvc.perform(get("/api/chat/sessions/" + sessionId + "/messages").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    void delete_session_removes_it() throws Exception {
        long sessionId = createSession();
        mvc.perform(delete("/api/chat/sessions/" + sessionId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        mvc.perform(get("/api/chat/sessions/" + sessionId + "/messages").header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound());
    }

    private long createSession() throws Exception {
        String body = mvc.perform(post("/api/chat/sessions").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"问答测试\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data")).longValue();
    }

    @Test
    void review_progress_stream_returns_sse() throws Exception {
        String projectBody = mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"进度推送项目\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        long projectId = ((Number) JsonPath.read(projectBody, "$.data.id")).longValue();

        BidDocument doc = new BidDocument();
        doc.setProjectId(projectId);
        doc.setFileName("投标文件.pdf");
        doc.setFilePath("projects/" + projectId + "/demo.pdf");
        doc.setFileHash((UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""));
        doc.setFileSize(1024L);
        doc.setVersion(1);
        doc.setParseStatus(0);
        documentMapper.insert(doc);

        String taskBody = mvc.perform(post("/api/projects/" + projectId + "/review")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"documentId\":" + doc.getId() + "}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        long taskId = ((Number) JsonPath.read(taskBody, "$.data")).longValue();

        mvc.perform(get("/api/review-tasks/" + taskId + "/stream").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
    }
}
