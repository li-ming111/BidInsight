package com.bidguard.document.dto;

import jakarta.validation.constraints.NotBlank;

public record UploadCompleteReq(@NotBlank String uploadId) {
}
