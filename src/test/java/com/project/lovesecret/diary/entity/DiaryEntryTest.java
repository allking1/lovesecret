package com.project.lovesecret.diary.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** BR-DI-2/3: EDITABLE ⇔ {@code now < createdAt + window}, derived from the timestamp only. */
class DiaryEntryTest {

    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final Duration MICRO = Duration.ofNanos(1_000);
    private static final Instant WRITTEN = Instant.parse("2026-11-17T02:00:00Z");
    private static final Instant DEADLINE = WRITTEN.plus(WINDOW);

    private final DiaryEntry entry = DiaryEntry.write(1, 10, "Hôm nay trời mưa", WRITTEN);

    @Test
    void BR_DI_2_editableUntilOneMicroBeforeDeadline() {
        assertThat(entry.isEditable(WRITTEN, WINDOW)).isTrue();
        assertThat(entry.isEditable(DEADLINE.minus(MICRO), WINDOW)).isTrue();
    }

    @Test
    void BR_DI_3_publishedExactlyAtDeadline_andAfter() {
        assertThat(entry.isEditable(DEADLINE, WINDOW)).isFalse();
        assertThat(entry.isEditable(DEADLINE.plus(MICRO), WINDOW)).isFalse();
        assertThat(entry.editableUntil(WINDOW)).isEqualTo(DEADLINE);
    }

    /** The query cutoff ({@code created_at <= now - window}) says PUBLISHED exactly when the entity does. */
    @Test
    void BR_DI_3_publishedCutoffAgreesWithIsEditable() {
        for (Instant now : new Instant[] {DEADLINE.minus(MICRO), DEADLINE, DEADLINE.plus(MICRO)}) {
            boolean publishedByQuery = !WRITTEN.isAfter(DiaryEntry.publishedCutoff(now, WINDOW));
            assertThat(publishedByQuery).as(now.toString()).isEqualTo(!entry.isEditable(now, WINDOW));
        }
    }

    @Test
    void BR_DI_2_editWithinWindow_changesContentAndUpdatedAt() {
        Instant now = DEADLINE.minus(MICRO);

        entry.edit("Hôm nay trời nắng", now, WINDOW);

        assertThat(entry.getContent()).isEqualTo("Hôm nay trời nắng");
        assertThat(entry.getUpdatedAt()).isEqualTo(now);
        assertThat(entry.getCreatedAt()).isEqualTo(WRITTEN);
    }

    @Test
    void BR_DI_3_editAtDeadline_refusedByTheEntityItself() {
        assertThatThrownBy(() -> entry.edit("Muộn", DEADLINE, WINDOW)).isInstanceOf(IllegalStateException.class);
        assertThat(entry.getContent()).isEqualTo("Hôm nay trời mưa");
    }

    @Test
    void isWrittenBy_onlyTheAuthor() {
        assertThat(entry.isWrittenBy(10)).isTrue();
        assertThat(entry.isWrittenBy(11)).isFalse();
    }
}
