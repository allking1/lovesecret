package com.project.lovesecret.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestSaved;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC 5.3 "Đăng ngay" (BR-DI-7) and "Viết lại" (BR-DI-8), with the BR-DI-3 and BR-BR-2 rules they share. */
@IntegrationTest
class DiaryPublishAndRewriteApiTest {

    private static final Duration MICRO = Duration.ofNanos(1_000);
    private static final String PUBLISHED_EARLY =
            "Bạn đã bấm Đăng ngay cho trang này nên nó đã hiện cho người kia đọc và không thể %s nữa.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    DiaryProperties properties;

    Pair pair;
    long an;

    @BeforeEach
    void pairUp() throws Exception {
        pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = TestPairing.userId(jdbc, "an@mail.com");
    }

    // --- BR-DI-7: publish now ---

    @Test
    void BR_DI_7_publish_partnerSeesAndSavesItAtOnce() throws Exception {
        Instant written = clock.instant();
        long id = TestDiary.writeId(mvc, pair.a(), "Không cần chờ");
        clock.advance(Duration.ofMinutes(1));
        Instant pressed = clock.instant();

        TestDiary.publish(mvc, pair.a(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.state").value("PUBLISHED"))
                .andExpect(jsonPath("$.writtenAt").value(written.toString()))
                .andExpect(jsonPath("$.editableUntil").doesNotExist())
                .andExpect(jsonPath("$.editRemainingMs").doesNotExist());

        assertThat(TestDiary.publishAtOf(jdbc, id)).isEqualTo(pressed);
        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].state").value("PUBLISHED"));
        TestDiary.entry(mvc, pair.b(), id).andExpect(status().isOk());
        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, id).andExpect(status().isCreated());
    }

    @Test
    void BR_DI_7_afterPublish_noChangeAllowed_messageSaysThePageWasPublishedNow() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Đã đăng");
        TestDiary.publish(mvc, pair.a(), id).andExpect(status().isOk());

        expectClosed(TestDiary.edit(mvc, pair.a(), id, "Sửa"), PUBLISHED_EARLY.formatted("sửa"));
        expectClosed(TestDiary.withdraw(mvc, pair.a(), id), PUBLISHED_EARLY.formatted("thu hồi"));
        expectClosed(TestDiary.redraft(mvc, pair.a(), id), PUBLISHED_EARLY.formatted("viết lại"));
        expectClosed(TestDiary.submit(mvc, pair.a(), id, "Đăng lại"), PUBLISHED_EARLY.formatted("đăng lại"));
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Đã đăng");
    }

    /** Pressed as the 5 minutes ran out, or twice: the page is PUBLISHED as asked, its moment unchanged. */
    @Test
    void BR_DI_7_publishAlreadyPublished_200Unchanged() throws Exception {
        Instant written = clock.instant();
        long byClock = TestDiary.writeId(mvc, pair.a(), "Hết giờ");
        long byButton = TestDiary.writeId(mvc, pair.a(), "Bấm hai lần");
        clock.advance(Duration.ofMinutes(1));
        Instant pressed = clock.instant();
        TestDiary.publish(mvc, pair.a(), byButton).andExpect(status().isOk());
        clock.advance(window());

        TestDiary.publish(mvc, pair.a(), byClock)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PUBLISHED"));
        TestDiary.publish(mvc, pair.a(), byButton)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PUBLISHED"));

        assertThat(TestDiary.publishAtOf(jdbc, byClock)).isEqualTo(written.plus(window()));
        assertThat(TestDiary.publishAtOf(jdbc, byButton)).isEqualTo(pressed);
    }

    /** The 5-minute message still applies to a page published by the clock (not by the button). */
    @Test
    void BR_DI_3_publishedByTheClock_redraftAndSubmitSayFiveMinutes() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Hết giờ");
        clock.advance(window());

        expectClosed(
                TestDiary.redraft(mvc, pair.a(), id),
                "Trang nhật ký chỉ viết lại được trong 5 phút đầu sau khi viết."
                        + " Trang này đã qua thời gian đó nên không thể viết lại nữa.");
        expectClosed(
                TestDiary.submit(mvc, pair.a(), id, "Muộn"),
                "Trang nhật ký chỉ đăng lại được trong 5 phút đầu sau khi viết."
                        + " Trang này đã qua thời gian đó nên không thể đăng lại nữa.");
    }

    @Test
    void BR_DI_7_publishDraft_publishedAtOnce() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Nháp");
        TestDiary.redraft(mvc, pair.a(), id).andExpect(status().isOk());
        clock.advance(Duration.ofHours(2));

        TestDiary.publish(mvc, pair.a(), id).andExpect(jsonPath("$.state").value("PUBLISHED"));

        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items[0].id").value(id));
        TestDiary.drafts(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(0));
    }

    // --- BR-DI-8: rewrite ---

    @Test
    void BR_DI_8_redraft_stopsTheClock_leavesTheTimeline_onlyAuthorSeesIt() throws Exception {
        Instant written = clock.instant();
        long id = TestDiary.writeId(mvc, pair.a(), "Viết vội quá");
        clock.advance(Duration.ofMinutes(2));

        TestDiary.redraft(mvc, pair.a(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.content").value("Viết vội quá"))
                .andExpect(jsonPath("$.writtenAt").value(written.toString()))
                .andExpect(jsonPath("$.editableUntil").doesNotExist())
                .andExpect(jsonPath("$.editRemainingMs").doesNotExist());
        clock.advance(Duration.ofDays(3)); // long past the first 5 minutes

        assertThat(TestDiary.publishAtOf(jdbc, id)).isNull();
        TestDiary.timeline(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.drafts(mvc, pair.a())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].state").value("DRAFT"))
                .andExpect(jsonPath("$.hasMore").value(false));
        TestDiary.entry(mvc, pair.a(), id).andExpect(jsonPath("$.state").value("DRAFT"));
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.drafts(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void BR_DI_8_draft_editAndWithdrawWithoutTimeLimit() throws Exception {
        long kept = TestDiary.writeId(mvc, pair.a(), "Bản đầu");
        long dropped = TestDiary.writeId(mvc, pair.a(), "Bỏ đi");
        TestDiary.redraft(mvc, pair.a(), kept).andExpect(status().isOk());
        TestDiary.redraft(mvc, pair.a(), dropped).andExpect(status().isOk());
        clock.advance(Duration.ofDays(1));

        TestDiary.edit(mvc, pair.a(), kept, "Bản viết lại")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.content").value("Bản viết lại"));
        TestDiary.withdraw(mvc, pair.a(), dropped).andExpect(status().isNoContent());

        assertThat(TestDiary.contentOf(jdbc, kept)).isEqualTo("Bản viết lại");
        assertThat(TestDiary.publishAtOf(jdbc, kept)).isNull();
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_DI_8_redraftDraft_200Unchanged() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Nháp");
        TestDiary.redraft(mvc, pair.a(), id).andExpect(status().isOk());
        clock.advance(window());

        TestDiary.redraft(mvc, pair.a(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DRAFT"));
        assertThat(TestDiary.publishAtOf(jdbc, id)).isNull();
    }

    @Test
    void BR_DI_8_redraftBoundary_lastMicroOfTheWindow() throws Exception {
        long early = TestDiary.writeId(mvc, pair.a(), "Kịp");
        long late = TestDiary.writeId(mvc, pair.a(), "Muộn");

        clock.advance(window().minus(MICRO));
        TestDiary.redraft(mvc, pair.a(), early).andExpect(jsonPath("$.state").value("DRAFT"));

        clock.advance(MICRO);
        TestDiary.redraft(mvc, pair.a(), late).andExpect(status().isConflict());
        clock.advance(MICRO);
        TestDiary.redraft(mvc, pair.a(), late).andExpect(status().isConflict());
        assertThat(TestDiary.publishAtOf(jdbc, early)).isNull();
    }

    // --- BR-DI-8: "Lưu nháp" from the composer ---

    @Test
    void BR_DI_8_saveDraftFromComposer_201Draft_neverPublishedOnItsOwn() throws Exception {
        Instant saved = clock.instant();

        String body = TestDiary.saveDraft(mvc, pair.a(), "  Để mai viết tiếp  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.content").value("Để mai viết tiếp"))
                .andExpect(jsonPath("$.writtenAt").value(saved.toString()))
                .andExpect(jsonPath("$.editableUntil").doesNotExist())
                .andExpect(jsonPath("$.editRemainingMs").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();
        clock.advance(Duration.ofDays(3));

        assertThat(TestDiary.publishAtOf(jdbc, id)).isNull();
        TestDiary.entry(mvc, pair.a(), id).andExpect(jsonPath("$.state").value("DRAFT"));
        TestDiary.drafts(mvc, pair.a())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id));
        TestDiary.timeline(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.drafts(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.entry(mvc, pair.b(), id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /** The same DRAFT as one reached by "Viết lại": edited without limit, posted with a fresh 5 minutes. */
    @Test
    void BR_DI_8_draftFromComposer_editThenPost() throws Exception {
        long id = JsonPath.<Number>read(
                        TestDiary.saveDraft(mvc, pair.a(), "Bản nháp")
                                .andReturn()
                                .getResponse()
                                .getContentAsString(),
                        "$.id")
                .longValue();
        clock.advance(Duration.ofHours(5));
        TestDiary.edit(mvc, pair.a(), id, "Bản nháp, sửa lại")
                .andExpect(jsonPath("$.state").value("DRAFT"));
        clock.advance(Duration.ofHours(1));
        Instant posted = clock.instant();

        TestDiary.submit(mvc, pair.a(), id, "Bản cuối")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("EDITABLE"))
                .andExpect(jsonPath("$.writtenAt").value(posted.toString()))
                .andExpect(jsonPath("$.editRemainingMs").value(window().toMillis()));
        clock.advance(window());
        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items[0].content").value("Bản cuối"));
    }

    @Test
    void BR_DI_8_saveDraftValidatedLikeWrite() throws Exception {
        TestDiary.saveDraft(mvc, pair.a(), " " + System.lineSeparator() + " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        TestDiary.saveDraft(mvc, pair.a(), "a".repeat(5001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Tối đa 5000 ký tự."));
        assertThat(TestDiary.entryCount(jdbc)).isZero();

        long id = JsonPath.<Number>read(
                        TestDiary.saveDraft(mvc, pair.a(), Normalizer.normalize(" ế ", Normalizer.Form.NFD))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString(),
                        "$.id")
                .longValue();
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("ế");
    }

    // --- BR-DI-8: post again ---

    @Test
    void BR_DI_8_submit_freshFiveMinutes_writtenAtIsNow_topOfTimeline() throws Exception {
        long rewritten = TestDiary.writeId(mvc, pair.a(), "Bản đầu");
        TestDiary.redraft(mvc, pair.a(), rewritten).andExpect(status().isOk());
        clock.advance(Duration.ofHours(1));
        long newer = TestDiary.writeId(mvc, pair.b(), "Bình viết trong lúc đó");
        clock.advance(Duration.ofHours(1));
        Instant posted = clock.instant();

        TestDiary.submit(mvc, pair.a(), rewritten, "Bản cuối")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("EDITABLE"))
                .andExpect(jsonPath("$.content").value("Bản cuối"))
                .andExpect(jsonPath("$.writtenAt").value(posted.toString()))
                .andExpect(
                        jsonPath("$.editableUntil").value(posted.plus(window()).toString()))
                .andExpect(jsonPath("$.editRemainingMs").value(window().toMillis()));

        TestDiary.drafts(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.timeline(mvc, pair.a())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(rewritten))
                .andExpect(jsonPath("$.items[1].id").value(newer));
        clock.advance(window().minus(MICRO));
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(1));
        TestDiary.edit(mvc, pair.a(), rewritten, "Sửa phút chót").andExpect(status().isOk());
        clock.advance(MICRO);
        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(rewritten))
                .andExpect(jsonPath("$.items[0].content").value("Sửa phút chót"));
    }

    /** Posting again a page that is still EDITABLE starts the 5 minutes over. */
    @Test
    void BR_DI_8_submitEditable_restartsTheWindow() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Bản đầu");
        clock.advance(Duration.ofMinutes(4));
        Instant posted = clock.instant();

        TestDiary.submit(mvc, pair.a(), id, "Bản hai")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editRemainingMs").value(window().toMillis()));

        assertThat(TestDiary.publishAtOf(jdbc, id)).isEqualTo(posted.plus(window()));
    }

    @Test
    void BR_DI_8_submitValidatedLikeWrite() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Bản đầu");
        TestDiary.redraft(mvc, pair.a(), id).andExpect(status().isOk());

        TestDiary.submit(mvc, pair.a(), id, " \n ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        TestDiary.submit(mvc, pair.a(), id, "a".repeat(5001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Tối đa 5000 ký tự."));
        assertThat(TestDiary.publishAtOf(jdbc, id)).isNull();

        TestDiary.submit(mvc, pair.a(), id, Normalizer.normalize("  Bản cuối ế ", Normalizer.Form.NFD))
                .andExpect(status().isOk());
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Bản cuối ế");
    }

    @Test
    void BR_DI_8_drafts_newestFirst_pagedBy20() throws Exception {
        Instant start = clock.instant().minus(Duration.ofDays(1));
        List<Long> ids = new ArrayList<>(); // oldest first
        for (int i = 0; i < 21; i++) {
            ids.add(TestDiary.insertDraft(
                    jdbc, pair.coupleId(), an, "Nháp " + i, start.plus(Duration.ofMinutes(i / 2))));
        }
        TestDiary.insertEntry(jdbc, pair.coupleId(), an, "Không phải nháp", start);

        String first = TestDiary.drafts(mvc, pair.a())
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String second = TestDiary.drafts(mvc, pair.a(), JsonPath.read(first, "$.nextCursor"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Long> all = new ArrayList<>();
        List<Number> firstIds = JsonPath.read(first, "$.items[*].id");
        List<Number> secondIds = JsonPath.read(second, "$.items[*].id");
        firstIds.forEach(n -> all.add(n.longValue()));
        secondIds.forEach(n -> all.add(n.longValue()));
        assertThat(all).containsExactlyElementsOf(ids.reversed());
    }

    // --- The partner (SPEC §7.1): a DRAFT or EDITABLE page looks missing; a PUBLISHED one is visible ---

    @Test
    void BR_DI_8_partnerTouchingDraft_404SameAsMissing() throws Exception {
        long draft = TestDiary.writeId(mvc, pair.a(), "Nháp của An");
        TestDiary.redraft(mvc, pair.a(), draft).andExpect(status().isOk());
        clock.advance(Duration.ofDays(1)); // a draft never turns PUBLISHED on its own
        long missing = draft + 1000;

        String expected = notFoundBody(TestDiary.entry(mvc, pair.b(), missing));
        for (long id : new long[] {draft, missing}) {
            assertThat(notFoundBody(TestDiary.entry(mvc, pair.b(), id))).isEqualTo(expected);
            assertThat(notFoundBody(TestDiary.edit(mvc, pair.b(), id, "Sửa trộm")))
                    .isEqualTo(expected);
            assertThat(notFoundBody(TestDiary.withdraw(mvc, pair.b(), id))).isEqualTo(expected);
            assertThat(notFoundBody(TestDiary.publish(mvc, pair.b(), id))).isEqualTo(expected);
            assertThat(notFoundBody(TestDiary.redraft(mvc, pair.b(), id))).isEqualTo(expected);
            assertThat(notFoundBody(TestDiary.submit(mvc, pair.b(), id, "Đăng trộm")))
                    .isEqualTo(expected);
            assertThat(notFoundBody(TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, id)))
                    .isEqualTo(expected);
        }
        assertThat(TestDiary.contentOf(jdbc, draft)).isEqualTo("Nháp của An");
        assertThat(TestDiary.publishAtOf(jdbc, draft)).isNull();
    }

    @Test
    void BR_DI_7_partnerPublishingEditablePage_404SameAsMissing() throws Exception {
        long editable = TestDiary.writeId(mvc, pair.a(), "Còn 5 phút");

        assertThat(notFoundBody(TestDiary.publish(mvc, pair.b(), editable)))
                .isEqualTo(notFoundBody(TestDiary.publish(mvc, pair.b(), editable + 1000)));
        assertThat(notFoundBody(TestDiary.redraft(mvc, pair.b(), editable)))
                .isEqualTo(notFoundBody(TestDiary.redraft(mvc, pair.b(), editable + 1000)));
        assertThat(TestDiary.publishAtOf(jdbc, editable)).isAfter(clock.instant());
    }

    @Test
    void BR_DI_3_partnerChangingPublishedPage_403NotAuthor() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Của An");
        clock.advance(window());

        expectNotAuthor(TestDiary.publish(mvc, pair.b(), id));
        expectNotAuthor(TestDiary.redraft(mvc, pair.b(), id));
        expectNotAuthor(TestDiary.submit(mvc, pair.b(), id, "Bình đăng"));
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Của An");
    }

    // --- BR-BR-2: PAUSED reads drafts, changes nothing ---

    @Test
    void BR_BR_2_paused_publishRedraftSubmit409_draftsStillReadable() throws Exception {
        long editable = TestDiary.writeId(mvc, pair.a(), "Còn sửa được");
        long draft = TestDiary.writeId(mvc, pair.a(), "Đang viết");
        TestDiary.redraft(mvc, pair.a(), draft).andExpect(status().isOk());
        long binh = TestPairing.userId(jdbc, "binh@mail.com");
        TestPairing.pause(jdbc, pair.coupleId(), binh, clock.instant());

        TestDiary.drafts(mvc, pair.a()).andExpect(jsonPath("$.items[0].id").value(draft));
        expectPaused(TestDiary.publish(mvc, pair.a(), editable));
        expectPaused(TestDiary.redraft(mvc, pair.a(), editable));
        expectPaused(TestDiary.submit(mvc, pair.a(), editable, "Đăng lại"));
        expectPaused(TestDiary.publish(mvc, pair.a(), draft));
        expectPaused(TestDiary.submit(mvc, pair.a(), draft, "Đăng lại"));
        expectPaused(TestDiary.edit(mvc, pair.a(), draft, "Sửa"));
        expectPaused(TestDiary.withdraw(mvc, pair.a(), draft));
        expectPaused(TestDiary.saveDraft(mvc, pair.a(), "Nháp mới"));
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(2);
        assertThat(TestDiary.publishAtOf(jdbc, draft)).isNull();
        assertThat(TestDiary.publishAtOf(jdbc, editable)).isAfter(clock.instant());
        assertThat(TestDiary.contentOf(jdbc, draft)).isEqualTo("Đang viết");
    }

    // --- Who may call (SPEC 5) ---

    @Test
    void notPaired_newEndpoints_403NotInCouple() throws Exception {
        Browser single = TestPairing.register(mvc, "mot@mail.com", "Một mình");
        long id = TestDiary.writeId(mvc, pair.a(), "Của An");

        expectNotInCouple(TestDiary.drafts(mvc, single));
        expectNotInCouple(TestDiary.saveDraft(mvc, single, "Chào"));
        expectNotInCouple(TestDiary.publish(mvc, single, id));
        expectNotInCouple(TestDiary.redraft(mvc, single, id));
        expectNotInCouple(TestDiary.submit(mvc, single, id, "Chào"));
        assertThat(TestDiary.publishAtOf(jdbc, id)).isAfter(clock.instant());
    }

    private Duration window() {
        return properties.editWindow();
    }

    private static void expectClosed(ResultActions actions, String message) throws Exception {
        actions.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DIARY_EDIT_WINDOW_CLOSED"))
                .andExpect(jsonPath("$.message").value(message));
    }

    private static String notFoundBody(ResultActions actions) throws Exception {
        return actions.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static void expectNotAuthor(ResultActions actions) throws Exception {
        actions.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_AUTHOR"));
    }

    private static void expectPaused(ResultActions actions) throws Exception {
        actions.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"))
                .andExpect(jsonPath("$.message", containsString("tạm ngưng")));
    }

    private static void expectNotInCouple(ResultActions actions) throws Exception {
        actions.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
    }
}
