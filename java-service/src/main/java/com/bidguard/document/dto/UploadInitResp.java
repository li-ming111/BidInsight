package com.bidguard.document.dto;

import java.util.List;

public record UploadInitResp(
    String uploadId,
    List<Integer> uploadedChunks,
    boolean instant
) {
}
