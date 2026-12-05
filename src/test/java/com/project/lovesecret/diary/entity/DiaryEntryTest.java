package com.project.lovesecret.diary.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** SPEC 4.3: the state derives from {@code publishAt} only (BR-DI-2, BR-DI-3, BR-DI-7, BR-DI-8). */
class DiaryEntryTest {

    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final Duration MICRO = Duration.ofNanos(1_000);
    private static final Instant WRITTEN = Instant.parse("2026-11-17T02:00:00Z");
    private static final Instant DEADLINE = WRITTEN.plus(WINDOW);

    private final DiaryEntry entry = DiaryEntry.write(1, 10, "Hôm nay trời mưa", WRITTEN, WINDOW);

    @Test
    void BR_DI_2_editableUntilOneMicroBeforeDeadline() {
        assertThat(entry.state(WRITTEN)).isEqualTo(DiaryEntryState.EDITABLE);
        assertThat(entry.state(DEADLINE.minus(MICRO))).isEqualTo(DiaryEntryState.EDITABLE);
        assertThat(entry.getPublishAt()).isEqualTo(DEADLINE);
    }

    @Test
    void BR_DI_3_publishedExactlyAtDeadline_andAfter() {
        assertThat(entry.state(DEADLINE)).isEqualTo(DiaryEntryState.PUBLISHED);
        assertThat(entry.state(DEADLINE.plus(MICRO))).isEqualTo(DiaryEntryState.PUBLISHED);
        assertThat(entry.wasPublishedEarly()).isFalse();
    }

    @Test
    void BR_DI_2_editWithinWindow_changesContentAndUpdatedAt_notTheDeadline() {
        Instant now = DEADLINE.minus(MICRO);

        entry.edit("Hôm nay trời nắng", now);

        assertThat(entry.getContent()).isEqualTo("Hôm nay trời nắng");
        assertThat(entry.getUpdatedAt()).isEqualTo(now);
        assertThat(entry.getWrittenAt()).isEqualTo(WRITTEN);
        assertThat(entry.getPublishAt()).isEqualTo(DEADLINE);
        assertThat(entry.wasPublishedEarly()).isFalse(); // edited at the last micro, published by the clock
    }

    @Test
    void BR_DI_3_editAtDeadline_refusedByTheEntityItself() {
        assertThatThrownBy(() -> entry.edit("Muộn", DEADLINE)).isInstanceOf(IllegalStateException.class);
        assertThat(entry.getContent()).isEqualTo("Hôm nay trời mưa");
    }

    // --- BR-DI-7: publish now ---

    @Test
    void BR_DI_7_publish_publishedFromThatMoment() {
        Instant now = WRITTEN.plus(Duration.ofMinutes(1));

        entry.publish(now);

        assertThat(entry.state(now.minus(MICRO))).isEqualTo(DiaryEntryState.EDITABLE);
        assertThat(entry.state(now)).isEqualTo(DiaryEntryState.PUBLISHED);
        assertThat(entry.getPublishAt()).isEqualTo(now);
        assertThat(entry.wasPublishedEarly()).isTrue();
        assertThat(entry.getWrittenAt()).isEqualTo(WRITTEN);
    }

    @Test
    void BR_DI_7_publishAtOrAfterDeadline_refusedByTheEntityItself() {
        assertThatThrownBy(() -> entry.publish(DEADLINE)).isInstanceOf(IllegalStateException.class);
        assertThat(entry.getPublishAt()).isEqualTo(DEADLINE);
    }

    @Test
    void BR_DI_7_publishDraft_publishedAtOnce() {
        Instant later = WRITTEN.plus(Duration.ofHours(3));
        entry.redraft(WRITTEN.plus(Duration.ofMinutes(1)));

        entry.publish(later);

        assertThat(entry.state(later)).isEqualTo(DiaryEntryState.PUBLISHED);
        assertThat(entry.wasPublishedEarly()).isTrue();
    }

    // --- BR-DI-8: rewrite, then post again ---

    @Test
    void BR_DI_8_redraft_stopsTheClock_draftForever() {
        Instant now = WRITTEN.plus(Duration.ofMinutes(2));

        entry.redraft(now);

        assertThat(entry.getPublishAt()).isNull();
        assertThat(entry.state(now)).isEqualTo(DiaryEntryState.DRAFT);
        assertThat(entry.state(DEADLINE.plus(Duration.ofDays(30)))).isEqualTo(DiaryEntryState.DRAFT);
        assertThat(entry.wasPublishedEarly()).isFalse();
    }

    @Test
    void BR_DI_8_draftFromComposer_startsAsDraft() {
        DiaryEntry draft = DiaryEntry.draft(1, 10, "Để mai viết tiếp", WRITTEN);

        assertThat(draft.state(WRITTEN)).isEqualTo(DiaryEntryState.DRAFT);
        assertThat(draft.state(WRITTEN.plus(Duration.ofDays(30)))).isEqualTo(DiaryEntryState.DRAFT);
        assertThat(draft.getPublishAt()).isNull();
        assertThat(draft.getWrittenAt()).isEqualTo(WRITTEN);
        assertThat(draft.getUpdatedAt()).isEqualTo(WRITTEN);
        assertThat(draft.wasPublishedEarly()).isFalse();
    }

    @Test
    void BR_DI_8_draftEditable_longAfterTheFirstFiveMinutes() {
        entry.redraft(WRITTEN.plus(Duration.ofMinutes(2)));
        Instant muchLater = DEADLINE.plus(Duration.ofDays(2));

        entry.edit("Viết lại cho kỹ", muchLater);

        assertThat(entry.getContent()).isEqualTo("Viết lại cho kỹ");
        assertThat(entry.state(muchLater)).isEqualTo(DiaryEntryState.DRAFT);
    }

    @Test
    void BR_DI_8_submit_freshWindowFromPosting_writtenAtMoves() {
        entry.redraft(WRITTEN.plus(Duration.ofMinutes(2)));
        Instant posted = DEADLINE.plus(Duration.ofHours(1));

        entry.submit("Bản cuối", posted, WINDOW);

        assertThat(entry.getContent()).isEqualTo("Bản cuối");
        assertThat(entry.getWrittenAt()).isEqualTo(posted);
        assertThat(entry.getPublishAt()).isEqualTo(posted.plus(WINDOW));
        assertThat(entry.state(posted.plus(WINDOW).minus(MICRO))).isEqualTo(DiaryEntryState.EDITABLE);
        assertThat(entry.state(posted.plus(WINDOW))).isEqualTo(DiaryEntryState.PUBLISHED);
        assertThat(entry.wasPublishedEarly()).isFalse();
    }

    @Test
    void BR_DI_8_redraftOrSubmitPublished_refusedByTheEntityItself() {
        assertThatThrownBy(() -> entry.redraft(DEADLINE)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> entry.submit("Muộn", DEADLINE, WINDOW)).isInstanceOf(IllegalStateException.class);
        assertThat(entry.getPublishAt()).isEqualTo(DEADLINE);
        assertThat(entry.getContent()).isEqualTo("Hôm nay trời mưa");
    }

    // --- BR-DI-3: a change is never judged before the previous one ---

    @Test
    void BR_DI_3_changeMoment_isNow_unlessThePageChangedLater() {
        Instant published = WRITTEN.plus(Duration.ofMinutes(2));
        entry.publish(published);

        assertThat(entry.changeMoment(published.minus(MICRO))).isEqualTo(published);
        assertThat(entry.state(entry.changeMoment(published.minus(MICRO)))).isEqualTo(DiaryEntryState.PUBLISHED);
        assertThat(entry.changeMoment(published.plus(MICRO))).isEqualTo(published.plus(MICRO));
    }

    @Test
    void BR_DI_3_changeDatedBeforeTheLastOne_refusedByTheEntityItself() {
        Instant edited = WRITTEN.plus(Duration.ofMinutes(2));
        entry.edit("Bản hai", edited);

        assertThatThrownBy(() -> entry.edit("Bản cũ hơn", edited.minus(MICRO)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(entry.getContent()).isEqualTo("Bản hai");
    }

    @Test
    void isWrittenBy_onlyTheAuthor() {
        assertThat(entry.isWrittenBy(10)).isTrue();
        assertThat(entry.isWrittenBy(11)).isFalse();
    }
}
