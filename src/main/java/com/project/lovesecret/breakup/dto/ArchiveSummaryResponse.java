package com.project.lovesecret.breakup.dto;

import java.time.LocalDate;

/**
 * One archive in the list (BR-BR-7).
 *
 * @param startedOn first day of the couple, in Asia/Ho_Chi_Minh
 * @param endedOn the day it ENDED, in Asia/Ho_Chi_Minh
 */
public record ArchiveSummaryResponse(long id, PartnerResponse partner, LocalDate startedOn, LocalDate endedOn) {}
