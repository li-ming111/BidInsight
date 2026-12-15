package com.bidguard.admin;

import com.bidguard.ai.PythonAiClient;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AdminApiTest {
    @Autowired
    MockMvc mvc;

    @MockitoBean
    PythonAiClient pythonAiClient;

    String token;

    @BeforeEach
    void setUp() throws Exception {
        token = login("admin", "admin123");
        when(pythonAiClient.syncKnowledge(anyList())).thenAnswer(invocation -> {
            List<Map<String, Object>> docs = invocation.getArgument(0);
            List<Map<String, Object>> counts = docs.stream()
                .map(doc -> Map.<String, Object>of("id", doc.get("id"), "chunk_count", 2))
                .toList();
            return Mono.just(Map.of("chunk_count", docs.size() * 2, "documents", counts));
        });
    }

    private String login(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void rules_list_returns_six_rules() throws Exception {
        mvc.perform(get("/api/admin/rules").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(6))
            .andExpect(jsonPath("$.data[0].ruleCode").value("PAGE_LIMIT"));
    }

    @Test
    void rules_update_changes_enabled_and_severity() throws Exception {
        String body = mvc.perform(get("/api/admin/rules").header("Authorization", "Bearer " + token))
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data[0].id")).longValue();
        int severity = (Integer) JsonPath.read(body, "$.data[0].severity");

        mvc.perform(put("/api/admin/rules/" + id).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":0,\"severity\":3}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.enabled").value(0))
            .andExpect(jsonPath("$.data.severity").value(3));

        mvc.perform(put("/api/admin/rules/" + id).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":1,\"severity\":" + severity + "}"))
            .andExpect(status().isOk());
    }

    @Test
    void rules_update_rejects_invalid_json() throws Exception {
        String body = mvc.perform(get("/api/admin/rules").header("Authorization", "Bearer " + token))
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data[0].id")).longValue();

        mvc.perform(put("/api/admin/rules/" + id).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"configJson\":\"not-json\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void admin_endpoints_reject_non_admin() throws Exception {
        String reviewerToken = login("reviewer", "reviewer123");
        mvc.perform(get("/api/admin/rules").header("Authorization", "Bearer " + reviewerToken))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + reviewerToken))
            .andExpect(status().isForbidden());
    }

    @Test
    void knowledge_crud_syncs_index() throws Exception {
        String body = mvc.perform(post("/api/admin/knowledge").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"测试法规\",\"docType\":1,\"content\":\"投标保证金不得超过百分之二\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(1))
            .andExpect(jsonPath("$.data.chunkCount").value(2))
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data.id")).longValue();

        mvc.perform(get("/api/admin/knowledge").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.id == " + id + ")]").isNotEmpty());

        mvc.perform(delete("/api/admin/knowledge/" + id).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
    }

    @Test
    void knowledge_sync_failure_marks_status() throws Exception {
        when(pythonAiClient.syncKnowledge(anyList())).thenReturn(Mono.error(new IllegalStateException("down")));

        String body = mvc.perform(post("/api/admin/knowledge").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"失败法规\",\"docType\":1,\"content\":\"内容\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(2))
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data.id")).longValue();

        mvc.perform(delete("/api/admin/knowledge/" + id).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
    }

    @Test
    void users_create_list_and_disable() throws Exception {
        String username = "u" + System.nanoTime();
        String body = mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"pass1234\",\"nickname\":\"测试用户\","
                    + "\"roles\":[\"USER\"]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.roles[0]").value("USER"))
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data.id")).longValue();

        mvc.perform(get("/api/admin/users?keyword=" + username).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(1));

        mvc.perform(put("/api/admin/users/" + id + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":0}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(0));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"pass1234\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void users_create_rejects_duplicate_username() throws Exception {
        String body = "{\"username\":\"admin\",\"password\":\"pass1234\"}";
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict());
    }

    @Test
    void users_cannot_disable_self() throws Exception {
        String me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
            .andReturn().getResponse().getContentAsString();
        long adminId = ((Number) JsonPath.read(me, "$.data.id")).longValue();

        mvc.perform(put("/api/admin/users/" + adminId + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":0}"))
            .andExpect(status().isConflict());
    }

    @Test
    void users_reset_password() throws Exception {
        String username = "p" + System.nanoTime();
        String body = mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"pass1234\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.data.id")).longValue();

        mvc.perform(put("/api/admin/users/" + id + "/password").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"newpass99\"}"))
            .andExpect(status().isOk());

        login(username, "newpass99");
    }
}
