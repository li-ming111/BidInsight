package com.bidguard.review.dto;

import jakarta.validation.constraints.NotNull;

public record ReviewStartReq(@NotNull(message = "documentId 不能为空") Long documentId) {
}
