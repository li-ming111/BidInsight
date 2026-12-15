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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SystemApiTest {
    @Autowired
    MockMvc mvc;

    @MockitoBean
    PythonAiClient pythonAiClient;

    String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin", "admin123");
    }

    private String login(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void dashboard_overview_returns_metrics() throws Exception {
        mvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.projectCount").isNumber())
            .andExpect(jsonPath("$.data.issueCount").isNumber())
            .andExpect(jsonPath("$.data.severityDistribution").exists())
            .andExpect(jsonPath("$.data.trend").isArray())
            .andExpect(jsonPath("$.data.topRules").isArray());
    }

    @Test
    void dashboard_rejects_non_admin() throws Exception {
        String reviewerToken = login("reviewer", "reviewer123");
        mvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + reviewerToken))
            .andExpect(status().isForbidden());
    }

    @Test
    void notifications_list_and_unread_count() throws Exception {
        mvc.perform(get("/api/notifications").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records").isArray());
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isNumber());
    }

    @Test
    void login_logs_are_recorded() throws Exception {
        mvc.perform(get("/api/admin/login-logs").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").isNumber())
            .andExpect(jsonPath("$.data.records").isArray());
    }

    @Test
    void online_users_after_login() throws Exception {
        mvc.perform(get("/api/admin/online-users").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    void logout_blacklists_token() throws Exception {
        String username = "lo" + System.nanoTime();
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"pass1234\"}"))
            .andExpect(status().isOk());
        String userToken = login(username, "pass1234");

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
            .andExpect(status().isOk());

        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + userToken))
            .andExpect(status().isOk());

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
            .andExpect(status().isUnauthorized());
    }
}
