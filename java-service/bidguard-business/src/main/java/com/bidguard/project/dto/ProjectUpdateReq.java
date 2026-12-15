package com.bidguard.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record ProjectUpdateReq(
    @NotBlank(message = "项目名称不能为空") @Size(max = 200) String projectName,
    @Size(max = 200) String tenderer,
    LocalDateTime bidDeadline,
    @Size(max = 500) String description
) {
}
