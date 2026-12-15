package com.bidguard.document.dto;

public record UploadChunkResp(
    String uploadId,
    int chunkIndex,
    int uploadedCount
) {
}
