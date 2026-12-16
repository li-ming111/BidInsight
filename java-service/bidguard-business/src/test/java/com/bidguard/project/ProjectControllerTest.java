package com.bidguard.project;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProjectControllerTest {
    @Autowired
    MockMvc mvc;

    String token;

    @BeforeEach
    void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
            .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.data.token");
    }

    @Test
    void create_project() throws Exception {
        mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"测试项目\",\"tenderer\":\"某单位\",\"bidDeadline\":\"2026-12-31 18:00:00\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").isNumber())
            .andExpect(jsonPath("$.data.projectName").value("测试项目"))
            .andExpect(jsonPath("$.data.status").value(0));
    }

    @Test
    void list_projects_page() throws Exception {
        mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"分页项目\",\"tenderer\":\"单位A\"}"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/projects?page=1&size=10").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(1))
            .andExpect(jsonPath("$.data.records").isArray())
            .andExpect(jsonPath("$.data.total").isNumber());
    }

    @Test
    void create_project_requires_token() throws Exception {
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"x\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void create_project_rejects_blank_name() throws Exception {
        mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void update_project_changes_fields() throws Exception {
        long projectId = createProject("待更新项目");
        mvc.perform(put("/api/projects/" + projectId).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"已更新项目\",\"tenderer\":\"新单位\",\"description\":\"新描述\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.projectName").value("已更新项目"))
            .andExpect(jsonPath("$.data.tenderer").value("新单位"));
    }

    @Test
    void update_status_changes_status() throws Exception {
        long projectId = createProject("状态项目");
        mvc.perform(put("/api/projects/" + projectId + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":2}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value(2));
    }

    @Test
    void update_status_rejects_invalid() throws Exception {
        long projectId = createProject("状态项目");
        mvc.perform(put("/api/projects/" + projectId + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":5}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void delete_project_removes_from_list() throws Exception {
        long projectId = createProject("待删除项目");
        mvc.perform(delete("/api/projects/" + projectId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        mvc.perform(get("/api/projects?page=1&size=100").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records[?(@.id == " + projectId + ")]").isEmpty());
    }

    @Test
    void get_project_detail_returns_project() throws Exception {
        long projectId = createProject("详情项目");
        mvc.perform(get("/api/projects/" + projectId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(projectId))
            .andExpect(jsonPath("$.data.projectName").value("详情项目"));
    }

    private long createProject(String name) throws Exception {
        String body = mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"" + name + "\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }
}
