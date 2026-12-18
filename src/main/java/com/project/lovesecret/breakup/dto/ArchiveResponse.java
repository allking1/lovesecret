package com.project.lovesecret.breakup.dto;

import java.time.LocalDate;

/** One archive with the size of its two tabs (decision of 18/12/2026: "Nhật ký" / "Bí mật"). */
public record ArchiveResponse(
        long id, PartnerResponse partner, LocalDate startedOn, LocalDate endedOn, long diaryCount, long secretCount) {}
