package com.project.lovesecret.saved.dto;

import com.project.lovesecret.saved.api.SourceType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** {@code POST /api/saved-items}: which original to copy (BR-SV-1). */
public record SaveItemRequest(
        @NotNull(message = "Thiếu loại mục cần lưu: DIARY_ENTRY hoặc SECRET.")
        SourceType sourceType,

        @NotNull(message = "Thiếu mã của mục cần lưu.") @Positive(message = "Mã của mục cần lưu phải là số dương.")
        Long sourceId) {}
