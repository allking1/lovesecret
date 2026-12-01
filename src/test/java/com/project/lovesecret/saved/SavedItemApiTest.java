package com.project.lovesecret.saved;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.diary.DiaryProperties;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestSaved;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC 5.9 Saved items for diary pages (BR-SV-1…3, BR-DI-4) and saving while PAUSED (BR-BR-2). */
@IntegrationTest
class SavedItemApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    DiaryProperties diary;

    @Autowired
    LimitsProperties limits;

    Pair pair;
    long an;
    long binh;

    @BeforeEach
    void pairUp() throws Exception {
        pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = TestPairing.userId(jdbc, "an@mail.com");
        binh = TestPairing.userId(jdbc, "binh@mail.com");
    }

    // --- BR-SV-1: a copy of the partner's PUBLISHED page ---

    @Test
    void BR_SV_1_saveCopiesEveryField() throws Exception {
        Instant writtenAt = clock.instant().minus(Duration.ofDays(1));
        long entryId = publishedEntryOfAn("Gửi Bình yêu");
        clock.advance(Duration.ofHours(1));
        Instant savedAt = clock.instant();

        String body = TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, entryId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("DIARY_ENTRY"))
                .andExpect(jsonPath("$.sourceId").value(entryId))
                .andExpect(jsonPath("$.authorName").value("An"))
                .andExpect(jsonPath("$.content").value("Gửi Bình yêu"))
                .andExpect(jsonPath("$.writtenAt").value(writtenAt.toString()))
                .andExpect(jsonPath("$.savedAt").value(savedAt.toString()))
                .andExpect(jsonPath("$.sourceExists").value(true))
                .andExpect(jsonPath("$.title").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        long savedId = ((Number) JsonPath.read(body, "$.id")).longValue();
        TestSaved.item(mvc, pair.b(), savedId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(savedId));
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM saved_item WHERE id = ?", savedId);
        assertThat(row)
                .containsEntry("owner_id", binh)
                .containsEntry("author_id", an)
                .containsEntry("couple_id", pair.coupleId())
                .containsEntry("source_type", "DIARY_ENTRY")
                .containsEntry("source_id", entryId)
                .containsEntry("content", "Gửi Bình yêu")
                .containsEntry("title", null);
        assertThat(body).doesNotContain("@mail.com");
    }

    @Test
    void BR_SV_1_locationPointsAtTheSavedItem() throws Exception {
        long entryId = publishedEntryOfAn("Một trang");

        String location = TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, entryId)
                .andExpect(header().exists("Location"))
                .andReturn()
                .getResponse()
                .getHeader("Location");

        long savedId = jdbc.queryForObject("SELECT id FROM saved_item", Long.class);
        assertThat(location).isEqualTo("/api/saved-items/" + savedId);
    }

    @Test
    void BR_SV_1_authorShownWithCurrentDisplayName() throws Exception {
        long savedId = TestSaved.saveEntry(mvc, pair.b(), publishedEntryOfAn("Trang cũ"));

        jdbc.update("UPDATE users SET display_name = 'An Nhiên' WHERE id = ?", an);

        TestSaved.item(mvc, pair.b(), savedId)
                .andExpect(jsonPath("$.authorName").value("An Nhiên"));
        TestSaved.list(mvc, pair.b())
                .andExpect(jsonPath("$.items[0].authorName").value("An Nhiên"));
    }

    // --- BR-DI-4: the reader saves the partner's PUBLISHED page; the timeline shows it ---

    @Test
    void BR_DI_4_savedPageCarriesSavedItemIdOnTimeline() throws Exception {
        long entryId = publishedEntryOfAn("Nhớ mãi");
        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items[0].savedItemId").doesNotExist());

        long savedId = TestSaved.saveEntry(mvc, pair.b(), entryId);

        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items[0].savedItemId").value(savedId));
        TestDiary.entry(mvc, pair.b(), entryId)
                .andExpect(jsonPath("$.savedItemId").value(savedId));
        TestDiary.timeline(mvc, pair.a())
                .andExpect(jsonPath("$.items[0].savedItemId").doesNotExist());
    }

    @Test
    void BR_SV_1_ownPage_403CannotSaveOwn_publishedOrEditable() throws Exception {
        long editable = TestDiary.writeId(mvc, pair.b(), "Của Bình, còn sửa được");
        long published = TestDiary.insertEntry(
                jdbc,
                pair.coupleId(),
                binh,
                "Của Bình, đã đăng",
                clock.instant().minus(Duration.ofDays(1)));

        for (long id : new long[] {editable, published}) {
            TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, id)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("CANNOT_SAVE_OWN"));
        }
        assertThat(TestSaved.savedCount(jdbc)).isZero();
    }

    /** SPEC §7.1: the partner's EDITABLE page, another couple's page and a missing one all look the same. */
    @Test
    void BR_SV_1_notVisible_404SameAsMissing() throws Exception {
        long editable = TestDiary.writeId(mvc, pair.a(), "Chưa cho xem");
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");
        long chi = TestPairing.userId(jdbc, "chi@mail.com");
        long otherCouple = TestDiary.insertEntry(
                jdbc, other.coupleId(), chi, "Của cặp khác", clock.instant().minus(Duration.ofDays(1)));

        String editableBody = notFoundBody(TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, editable));

        assertThat(editableBody)
                .isEqualTo(notFoundBody(TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, otherCouple)))
                .isEqualTo(notFoundBody(TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, editable + 1000)))
                // No Secret can be saved before slice 8.
                .isEqualTo(notFoundBody(TestSaved.save(mvc, pair.b(), "SECRET", editable)));
        assertThat(TestSaved.savedCount(jdbc)).isZero();
    }

    @Test
    void BR_SV_1_partnerPageBecomesSavableExactlyAtFiveMinutes() throws Exception {
        long entryId = TestDiary.writeId(mvc, pair.a(), "Đúng lúc");

        clock.advance(diary.editWindow().minusNanos(1_000));
        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, entryId).andExpect(status().isNotFound());

        clock.advance(Duration.ofNanos(1_000));
        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, entryId).andExpect(status().isCreated());
    }

    @Test
    void invalidRequest_400WithFields() throws Exception {
        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.sourceId").value("Mã của mục cần lưu phải là số dương."));
        TestSaved.save(mvc, pair.b(), "KHONG_CO", 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(TestSaved.savedCount(jdbc)).isZero();
    }

    // --- BR-SV-2: once per item; save and unsave while ACTIVE or PAUSED ---

    @Test
    void BR_SV_2_saveTwice_409AlreadySaved() throws Exception {
        long entryId = publishedEntryOfAn("Một lần thôi");
        TestSaved.saveEntry(mvc, pair.b(), entryId);

        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, entryId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_SAVED"))
                .andExpect(jsonPath("$.message").value("Bạn đã lưu mục này rồi. Xem lại trong trang Đã lưu."));

        assertThat(TestSaved.savedCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_SV_2_unsave_204_thenSavableAgain() throws Exception {
        long entryId = publishedEntryOfAn("Lưu rồi bỏ");
        long savedId = TestSaved.saveEntry(mvc, pair.b(), entryId);

        TestSaved.unsave(mvc, pair.b(), savedId).andExpect(status().isNoContent());

        assertThat(TestSaved.savedCount(jdbc)).isZero();
        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items[0].savedItemId").doesNotExist());
        TestSaved.unsave(mvc, pair.b(), savedId).andExpect(status().isNotFound());
        TestSaved.item(mvc, pair.b(), savedId).andExpect(status().isNotFound());
        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, entryId).andExpect(status().isCreated());
    }

    @Test
    void BR_SV_2_someoneElsesSavedItem_404() throws Exception {
        long savedId = TestSaved.saveEntry(mvc, pair.b(), publishedEntryOfAn("Của Bình lưu"));
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");

        TestSaved.unsave(mvc, pair.a(), savedId).andExpect(status().isNotFound());
        TestSaved.item(mvc, pair.a(), savedId).andExpect(status().isNotFound());
        TestSaved.unsave(mvc, other.a(), savedId).andExpect(status().isNotFound());
        TestSaved.list(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(0));
        assertThat(TestSaved.savedCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_BR_2_paused_saveAndUnsaveStillAllowed() throws Exception {
        long first = publishedEntryOfAn("Trang một");
        long second = publishedEntryOfAn("Trang hai");
        long savedFirst = TestSaved.saveEntry(mvc, pair.b(), first);
        TestPairing.pause(jdbc, pair.coupleId(), an, clock.instant());

        TestSaved.save(mvc, pair.b(), TestSaved.DIARY_ENTRY, second).andExpect(status().isCreated());
        TestSaved.unsave(mvc, pair.b(), savedFirst).andExpect(status().isNoContent());
        TestSaved.list(mvc, pair.b())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].sourceId").value(second));
    }

    // --- BR-SV-3: the copy outlives the original; the page knows the original is gone ---

    @Test
    void BR_SV_3_originalDeleted_copyStays_sourceExistsFalse() throws Exception {
        long gone = publishedEntryOfAn("Sẽ biến mất");
        long kept = publishedEntryOfAn("Vẫn còn");
        long savedGone = TestSaved.saveEntry(mvc, pair.b(), gone);
        clock.advance(Duration.ofSeconds(1));
        TestSaved.saveEntry(mvc, pair.b(), kept);

        jdbc.update("DELETE FROM diary_entry WHERE id = ?", gone); // as a Secret's author will (BR-SC-12)

        TestSaved.list(mvc, pair.b())
                .andExpect(jsonPath("$.items[0].sourceId").value(kept))
                .andExpect(jsonPath("$.items[0].sourceExists").value(true))
                .andExpect(jsonPath("$.items[1].sourceId").value(gone))
                .andExpect(jsonPath("$.items[1].sourceExists").value(false))
                .andExpect(jsonPath("$.items[1].content").value("Sẽ biến mất"));
        TestSaved.item(mvc, pair.b(), savedGone)
                .andExpect(jsonPath("$.sourceExists").value(false));
        TestSaved.unsave(mvc, pair.b(), savedGone).andExpect(status().isNoContent());
        assertThat(TestSaved.savedCount(jdbc)).isEqualTo(1);
    }

    // --- The "Đã lưu" list: most recently saved first, pages of limits.page-size ---

    @Test
    void list_mostRecentlySavedFirst_pagedBy20() throws Exception {
        List<Long> savedIds = new ArrayList<>(); // in saving order
        for (int i = 0; i < limits.pageSize() + 1; i++) {
            // Older entries are saved later, so saving order differs from writing order.
            long entryId = TestDiary.insertEntry(
                    jdbc, pair.coupleId(), an, "Trang " + i, clock.instant().minus(Duration.ofDays(30 - i)));
            savedIds.add(TestSaved.saveEntry(mvc, pair.b(), entryId));
            if (i % 2 == 1) {
                clock.advance(Duration.ofSeconds(1)); // two saves share each instant: the id breaks the tie
            }
        }

        String first = TestSaved.list(mvc, pair.b())
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String second = TestSaved.list(mvc, pair.b(), JsonPath.read(first, "$.nextCursor"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Long> listed = new ArrayList<>();
        JsonPath.<List<Number>>read(first, "$.items[*].id").forEach(n -> listed.add(n.longValue()));
        JsonPath.<List<Number>>read(second, "$.items[*].id").forEach(n -> listed.add(n.longValue()));
        assertThat(listed).containsExactlyElementsOf(savedIds.reversed());
    }

    @Test
    void list_malformedCursor_400() throws Exception {
        TestSaved.list(mvc, pair.b(), "!!!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.cursor").value("Con trỏ phân trang không hợp lệ."));
    }

    // --- Who may call (SPEC 5) ---

    @Test
    void notPaired_allEndpoints_403NotInCouple() throws Exception {
        Browser single = TestPairing.register(mvc, "mot@mail.com", "Một mình");
        long entryId = publishedEntryOfAn("Của An");
        long savedId = TestSaved.saveEntry(mvc, pair.b(), entryId);

        expectNotInCouple(TestSaved.save(mvc, single, TestSaved.DIARY_ENTRY, entryId));
        expectNotInCouple(TestSaved.list(mvc, single));
        expectNotInCouple(TestSaved.item(mvc, single, savedId));
        expectNotInCouple(TestSaved.unsave(mvc, single, savedId));
        assertThat(TestSaved.savedCount(jdbc)).isEqualTo(1);
    }

    // --- Schema and configuration agree ---

    /** VARCHAR counts characters; raising limits.secret-title needs a new migration for the saved copy. */
    @Test
    void titleColumnFitsSecretTitleLimit() {
        Integer column = jdbc.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'saved_item' AND column_name = 'title'",
                Integer.class);

        assertThat(column).isGreaterThanOrEqualTo(limits.secretTitle());
    }

    /** A page of An's, already PUBLISHED (written a day ago). */
    private long publishedEntryOfAn(String content) {
        return TestDiary.insertEntry(
                jdbc, pair.coupleId(), an, content, clock.instant().minus(Duration.ofDays(1)));
    }

    private static String notFoundBody(ResultActions actions) throws Exception {
        return actions.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static void expectNotInCouple(ResultActions actions) throws Exception {
        actions.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
    }
}
