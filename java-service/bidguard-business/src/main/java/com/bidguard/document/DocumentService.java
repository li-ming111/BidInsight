package com.bidguard.document;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bidguard.common.BizException;
import com.bidguard.document.dto.DocumentResp;
import com.bidguard.document.dto.UploadChunkResp;
import com.bidguard.document.dto.UploadCompleteReq;
import com.bidguard.document.dto.UploadInitReq;
import com.bidguard.document.dto.UploadInitResp;
import com.bidguard.document.entity.BidDocument;
import com.bidguard.document.mapper.DocumentMapper;
import com.bidguard.project.ProjectService;
import io.minio.ComposeObjectArgs;
import io.minio.ComposeSource;
import io.minio.CopyObjectArgs;
import io.minio.CopySource;
import io.minio.messages.DeleteObject;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectsArgs;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class DocumentService {
    private static final long COMPOSE_MIN_PART = 5L * 1024 * 1024;
    private static final Duration UPLOAD_TTL = Duration.ofHours(24);

    private final DocumentMapper documentMapper;
    private final ProjectService projectService;
    private final MinioClient minioClient;
    private final StringRedisTemplate redis;
    private final String bucket;
    private volatile boolean bucketReady = false;

    public DocumentService(DocumentMapper documentMapper, ProjectService projectService, MinioClient minioClient,
                           StringRedisTemplate redis, @Value("${bidguard.minio.bucket}") String bucket) {
        this.documentMapper = documentMapper;
        this.projectService = projectService;
        this.minioClient = minioClient;
        this.redis = redis;
        this.bucket = bucket;
    }

    @PostConstruct
    void initBucket() {
        ensureBucket();
    }

    private synchronized void ensureBucket() {
        if (bucketReady) {
            return;
        }
        try {
            if (!minioClient.bucketExists(io.minio.BucketExistsArgs.builder().bucket(bucket).build())) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
            bucketReady = true;
        } catch (Exception e) {
            log.warn("MinIO bucket 初始化失败（稍后重试）: {}", e.getMessage());
        }
    }

    public UploadInitResp init(Long projectId, UploadInitReq req) {
        projectService.requireAccessible(projectId);
        BidDocument existing = findExisting(projectId, req.fileHash());
        if (existing != null) {
            return new UploadInitResp("instant-" + existing.getId(), List.of(), true);
        }
        String uploadId = UUID.randomUUID().toString().replace("-", "");
        String metaKey = "upload:" + uploadId;
        String chunksKey = chunksKey(uploadId);
        Map<String, String> meta = Map.of(
            "projectId", String.valueOf(projectId),
            "fileName", req.fileName(),
            "fileSize", String.valueOf(req.fileSize()),
            "fileHash", req.fileHash(),
            "totalChunks", String.valueOf(req.totalChunks())
        );
        redis.opsForHash().putAll(metaKey, meta);
        redis.expire(metaKey, UPLOAD_TTL);
        redis.delete(chunksKey);
        return new UploadInitResp(uploadId, List.of(), false);
    }

    public UploadChunkResp upload(Long projectId, String uploadId, Integer chunkIndex, MultipartFile file) {
        Map<Object, Object> meta = requireMeta(projectId, uploadId);
        int totalChunks = Integer.parseInt(String.valueOf(meta.get("totalChunks")));
        if (chunkIndex == null || chunkIndex < 0 || chunkIndex >= totalChunks) {
            throw BizException.badRequest("chunkIndex 超出范围");
        }
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("分片内容为空");
        }
        ensureBucket();
        String objectName = "tmp/" + uploadId + "/" + chunkIndex;
        try (InputStream in = file.getInputStream()) {
            minioClient.putObject(PutObjectArgs.builder()
                .bucket(bucket)
                .object(objectName)
                .stream(in, file.getSize(), -1)
                .contentType("application/octet-stream")
                .build());
        } catch (Exception e) {
            throw BizException.internal("分片上传失败: " + e.getMessage());
        }
        String chunksKey = chunksKey(uploadId);
        redis.opsForSet().add(chunksKey, String.valueOf(chunkIndex));
        redis.expire(chunksKey, UPLOAD_TTL);
        Long count = redis.opsForSet().size(chunksKey);
        return new UploadChunkResp(uploadId, chunkIndex, count == null ? 0 : count.intValue());
    }

    public DocumentResp complete(Long projectId, UploadCompleteReq req) {
        String uploadId = req.uploadId();
        if (uploadId.startsWith("instant-")) {
            long docId = Long.parseLong(uploadId.substring("instant-".length()));
            BidDocument doc = documentMapper.selectById(docId);
            if (doc == null || !doc.getProjectId().equals(projectId)) {
                throw BizException.notFound("秒传文档不存在");
            }
            return toResp(doc);
        }
        Map<Object, Object> meta = requireMeta(projectId, uploadId);
        int totalChunks = Integer.parseInt(String.valueOf(meta.get("totalChunks")));
        Long uploaded = redis.opsForSet().size(chunksKey(uploadId));
        if (uploaded == null || uploaded < totalChunks) {
            throw BizException.badRequest("分片未上传完整");
        }
        String fileName = String.valueOf(meta.get("fileName"));
        String fileHash = String.valueOf(meta.get("fileHash"));
        long fileSize = Long.parseLong(String.valueOf(meta.get("fileSize")));
        String ext = "";
        int dot = fileName.lastIndexOf('.');
        if (dot >= 0) {
            ext = fileName.substring(dot);
        }
        String finalPath = "projects/" + projectId + "/" + UUID.randomUUID().toString().replace("-", "") + ext;
        ensureBucket();
        mergeChunks(uploadId, finalPath, totalChunks, fileSize);

        BidDocument doc = new BidDocument();
        doc.setProjectId(projectId);
        doc.setFileName(fileName);
        doc.setFilePath(finalPath);
        doc.setFileHash(fileHash);
        doc.setFileSize(fileSize);
        doc.setVersion(1);
        doc.setParseStatus(0);
        try {
            documentMapper.insert(doc);
        } catch (DuplicateKeyException e) {
            BidDocument existing = findExisting(projectId, fileHash);
            if (existing == null) {
                throw BizException.internal("文档保存失败");
            }
            cleanupTmp(uploadId, totalChunks);
            cleanupRedis(uploadId);
            return toResp(existing);
        }
        cleanupTmp(uploadId, totalChunks);
        cleanupRedis(uploadId);
        return toResp(documentMapper.selectById(doc.getId()));
    }

    public List<DocumentResp> listByProject(Long projectId) {
        projectService.requireAccessible(projectId);
        return documentMapper.selectList(new LambdaQueryWrapper<BidDocument>()
                .eq(BidDocument::getProjectId, projectId)
                .orderByDesc(BidDocument::getId))
            .stream().map(this::toResp).toList();
    }

    public void delete(Long projectId, Long documentId) {
        BidDocument doc = requireDocument(projectId, documentId);
        documentMapper.deleteById(documentId);
        try {
            minioClient.removeObject(io.minio.RemoveObjectArgs.builder()
                .bucket(bucket).object(doc.getFilePath()).build());
        } catch (Exception e) {
            log.warn("删除文档对象失败: {}", e.getMessage());
        }
    }

    public BidDocument requireDocument(Long projectId, Long documentId) {
        BidDocument doc = documentMapper.selectById(documentId);
        if (doc == null || !doc.getProjectId().equals(projectId)) {
            throw BizException.notFound("文档不存在");
        }
        return doc;
    }

    private void mergeChunks(String uploadId, String finalPath, int totalChunks, long fileSize) {
        try {
            if (totalChunks == 1) {
                minioClient.copyObject(CopyObjectArgs.builder()
                    .bucket(bucket)
                    .object(finalPath)
                    .source(CopySource.builder().bucket(bucket).object(chunkObject(uploadId, 0)).build())
                    .build());
            } else if (fileSize < COMPOSE_MIN_PART) {
                ByteArrayOutputStream merged = new ByteArrayOutputStream();
                for (int i = 0; i < totalChunks; i++) {
                    try (InputStream in = minioClient.getObject(GetObjectArgs.builder()
                            .bucket(bucket).object(chunkObject(uploadId, i)).build())) {
                        in.transferTo(merged);
                    }
                }
                byte[] bytes = merged.toByteArray();
                minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket).object(finalPath)
                    .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                    .build());
            } else {
                List<ComposeSource> sources = new ArrayList<>();
                for (int i = 0; i < totalChunks; i++) {
                    sources.add(ComposeSource.builder().bucket(bucket).object(chunkObject(uploadId, i)).build());
                }
                minioClient.composeObject(ComposeObjectArgs.builder()
                    .bucket(bucket).object(finalPath).sources(sources).build());
            }
        } catch (Exception e) {
            throw BizException.internal("合并分片失败: " + e.getMessage());
        }
    }

    private void cleanupTmp(String uploadId, int totalChunks) {
        try {
            List<DeleteObject> objects = new ArrayList<>();
            for (int i = 0; i < totalChunks; i++) {
                objects.add(new DeleteObject(chunkObject(uploadId, i)));
            }
            minioClient.removeObjects(RemoveObjectsArgs.builder().bucket(bucket).objects(objects).build());
        } catch (Exception e) {
            log.warn("清理临时分片失败: {}", e.getMessage());
        }
    }

    private void cleanupRedis(String uploadId) {
        redis.delete(List.of("upload:" + uploadId, chunksKey(uploadId)));
    }

    private Map<Object, Object> requireMeta(Long projectId, String uploadId) {
        Map<Object, Object> meta = redis.opsForHash().entries("upload:" + uploadId);
        if (meta.isEmpty() || !String.valueOf(projectId).equals(String.valueOf(meta.get("projectId")))) {
            throw BizException.notFound("上传会话不存在或已过期");
        }
        return meta;
    }

    private BidDocument findExisting(Long projectId, String fileHash) {
        return documentMapper.selectOne(new LambdaQueryWrapper<BidDocument>()
            .eq(BidDocument::getProjectId, projectId)
            .eq(BidDocument::getFileHash, fileHash));
    }

    private String chunkObject(String uploadId, int index) {
        return "tmp/" + uploadId + "/" + index;
    }

    private String chunksKey(String uploadId) {
        return "upload:" + uploadId + ":chunks";
    }

    private DocumentResp toResp(BidDocument d) {
        return new DocumentResp(d.getId(), d.getProjectId(), d.getFileName(), d.getFileSize(),
            d.getPageCount(), d.getVersion(), d.getParseStatus(), d.getCreatedAt());
    }
}
