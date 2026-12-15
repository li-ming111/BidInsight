package com.bidguard.document;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.jayway.jsonpath.JsonPath;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DocumentUploadTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    MinioClient minioClient;
    @Autowired
    DocumentMapper documentMapper;
    @Value("${bidguard.minio.bucket}")
    String bucket;

    String token;
    long projectId;

    @BeforeEach
    void setup() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
            .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.data.token");
        String pbody = mvc.perform(post("/api/projects").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"上传项目-" + UUID.randomUUID() + "\"}"))
            .andReturn().getResponse().getContentAsString();
        projectId = ((Number) JsonPath.read(pbody, "$.data.id")).longValue();
    }

    private String initBody(String hash, int chunks) {
        return "{\"fileName\":\"a.pdf\",\"fileSize\":1024,\"fileHash\":\"" + hash + "\",\"totalChunks\":" + chunks + "}";
    }

    private String initUpload(String hash, int chunks) throws Exception {
        String body = mvc.perform(post("/api/projects/" + projectId + "/documents/init")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(initBody(hash, chunks)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.uploadId").isNotEmpty())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.uploadId");
    }

    @Test
    void init_upload_returns_upload_id() throws Exception {
        String hash = "a".repeat(64);
        mvc.perform(post("/api/projects/" + projectId + "/documents/init")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(initBody(hash, 1)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.uploadId").isNotEmpty())
            .andExpect(jsonPath("$.data.instant").value(false));
    }

    @Test
    void duplicate_chunk_is_idempotent() throws Exception {
        String hash = "b".repeat(64);
        String uploadId = initUpload(hash, 1);
        MockMultipartFile chunk = new MockMultipartFile("file", "a.pdf", "application/pdf", "hello".getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < 2; i++) {
            mvc.perform(multipart("/api/projects/" + projectId + "/documents/upload")
                    .file(chunk)
                    .param("uploadId", uploadId)
                    .param("chunkIndex", "0")
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadedCount").value(1));
        }
    }

    @Test
    void upload_complete_creates_document() throws Exception {
        String hash = "c".repeat(64);
        String uploadId = initUpload(hash, 1);
        MockMultipartFile chunk = new MockMultipartFile("file", "a.pdf", "application/pdf", "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/projects/" + projectId + "/documents/upload")
                .file(chunk).param("uploadId", uploadId).param("chunkIndex", "0")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());

        mvc.perform(post("/api/projects/" + projectId + "/documents/complete")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"uploadId\":\"" + uploadId + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").isNumber())
            .andExpect(jsonPath("$.data.parseStatus").value(0))
            .andExpect(jsonPath("$.data.fileName").value("a.pdf"));
    }

    @Test
    void init_upload_same_hash_is_instant() throws Exception {
        String hash = "d".repeat(64);
        String uploadId = initUpload(hash, 1);
        MockMultipartFile chunk = new MockMultipartFile("file", "a.pdf", "application/pdf", "instant-bytes".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/projects/" + projectId + "/documents/upload")
                .file(chunk).param("uploadId", uploadId).param("chunkIndex", "0")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        mvc.perform(post("/api/projects/" + projectId + "/documents/complete")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"uploadId\":\"" + uploadId + "\"}"))
            .andExpect(status().isOk());

        mvc.perform(post("/api/projects/" + projectId + "/documents/init")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(initBody(hash, 1)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.instant").value(true));
    }

    @Test
    void multi_chunk_upload_merges_content() throws Exception {
        String hash = "e".repeat(64);
        String[] parts = {"PART-ONE-", "PART-TWO"};
        String body = mvc.perform(post("/api/projects/" + projectId + "/documents/init")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(initBody(hash, 2)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String uploadId = JsonPath.read(body, "$.data.uploadId");
        for (int i = 0; i < parts.length; i++) {
            MockMultipartFile chunk = new MockMultipartFile("file", "a.pdf", "application/pdf", parts[i].getBytes(StandardCharsets.UTF_8));
            mvc.perform(multipart("/api/projects/" + projectId + "/documents/upload")
                    .file(chunk).param("uploadId", uploadId).param("chunkIndex", String.valueOf(i))
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadedCount").value(i + 1));
        }
        mvc.perform(post("/api/projects/" + projectId + "/documents/complete")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"uploadId\":\"" + uploadId + "\"}"))
            .andExpect(status().isOk());
        BidDocument doc = documentMapper.selectOne(new LambdaQueryWrapper<BidDocument>()
            .eq(BidDocument::getProjectId, projectId).eq(BidDocument::getFileHash, hash));
        try (var in = minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(doc.getFilePath()).build())) {
            assertArrayEquals("PART-ONE-PART-TWO".getBytes(StandardCharsets.UTF_8), in.readAllBytes());
        }
    }

    @Test
    void delete_document_removes_from_list() throws Exception {
        BidDocument doc = new BidDocument();
        doc.setProjectId(projectId);
        doc.setFileName("del.pdf");
        doc.setFilePath("projects/" + projectId + "/del.pdf");
        doc.setFileHash((UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""));
        doc.setFileSize(10L);
        doc.setVersion(1);
        doc.setParseStatus(0);
        documentMapper.insert(doc);

        mvc.perform(delete("/api/projects/" + projectId + "/documents/" + doc.getId())
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());

        mvc.perform(get("/api/projects/" + projectId + "/documents").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.id == " + doc.getId() + ")]").isEmpty());
    }
}
