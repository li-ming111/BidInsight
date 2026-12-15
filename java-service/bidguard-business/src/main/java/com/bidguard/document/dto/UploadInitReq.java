package com.bidguard.document.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record UploadInitReq(
    @NotBlank String fileName,
    @NotNull @Positive Long fileSize,
    @NotBlank @Pattern(regexp = "^[a-f0-9]{64}$") String fileHash,
    @NotNull @Min(1) Integer totalChunks
) {
}
