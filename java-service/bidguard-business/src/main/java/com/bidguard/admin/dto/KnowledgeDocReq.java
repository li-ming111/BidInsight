package com.bidguard.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record KnowledgeDocReq(
    @NotBlank @Size(max = 255) String title,
    @NotNull @Min(1) @Max(3) Integer docType,
    @NotBlank String content
) {
}
