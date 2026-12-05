package com.project.lovesecret.diary.entity;

/**
 * Where a diary page is in its life (SPEC 4.3). Never stored: {@link DiaryEntry#state} derives it from
 * {@code publish_at} and "now" on every request, so no job is needed to make a page public on time.
 */
public enum DiaryEntryState {
    /** "Đang viết" after Viết lại (BR-DI-8): no countdown, seen only by the author. */
    DRAFT,
    /** The first 5 minutes after writing or posting again (BR-DI-2): seen only by the author. */
    EDITABLE,
    /** Public to the partner, frozen for good (BR-DI-3). */
    PUBLISHED
}
