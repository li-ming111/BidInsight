package com.bidguard.document;

import com.bidguard.common.Result;
import com.bidguard.document.dto.DocumentResp;
import com.bidguard.document.dto.UploadChunkResp;
import com.bidguard.document.dto.UploadCompleteReq;
import com.bidguard.document.dto.UploadInitReq;
import com.bidguard.document.dto.UploadInitResp;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/projects/{projectId}/documents")
@PreAuthorize("isAuthenticated()")
public class DocumentController {
    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping("/init")
    public Result<UploadInitResp> init(@PathVariable Long projectId, @Valid @RequestBody UploadInitReq req) {
        return Result.ok(documentService.init(projectId, req));
    }

    @PostMapping("/upload")
    public Result<UploadChunkResp> upload(@PathVariable Long projectId,
                                          @RequestParam("uploadId") String uploadId,
                                          @RequestParam("chunkIndex") Integer chunkIndex,
                                          @RequestParam("file") MultipartFile file) {
        return Result.ok(documentService.upload(projectId, uploadId, chunkIndex, file));
    }

    @PostMapping("/complete")
    public Result<DocumentResp> complete(@PathVariable Long projectId, @Valid @RequestBody UploadCompleteReq req) {
        return Result.ok(documentService.complete(projectId, req));
    }

    @GetMapping
    public Result<List<DocumentResp>> list(@PathVariable Long projectId) {
        return Result.ok(documentService.listByProject(projectId));
    }

    @DeleteMapping("/{documentId}")
    public Result<Void> delete(@PathVariable Long projectId, @PathVariable Long documentId) {
        documentService.delete(projectId, documentId);
        return Result.ok(null);
    }
}
