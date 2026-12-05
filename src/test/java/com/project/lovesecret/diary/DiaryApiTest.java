package com.project.lovesecret.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC 5.3 Diary (BR-DI-1…3, BR-DI-6) and the couple rules every couple feature follows (SPEC 5, BR-BR-2). */
@IntegrationTest
class DiaryApiTest {

    private static final Duration MICRO = Duration.ofNanos(1_000);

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
    long binh;

    @BeforeEach
    void pairUp() throws Exception {
        pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = TestPairing.userId(jdbc, "an@mail.com");
        binh = TestPairing.userId(jdbc, "binh@mail.com");
    }

    // --- BR-DI-1: one shared timeline, both write, text only ---

    @Test
    void BR_DI_1_write_201WithLocationAndOwnEditableView() throws Exception {
        Instant now = clock.instant();

        String body = TestDiary.write(mvc, pair.a(), "Trang đầu tiên")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.authorName").value("An"))
                .andExpect(jsonPath("$.content").value("Trang đầu tiên"))
                .andExpect(jsonPath("$.writtenAt").value(now.toString()))
                .andExpect(jsonPath("$.state").value("EDITABLE"))
                .andExpect(jsonPath("$.editableUntil").value(now.plus(window()).toString()))
                .andExpect(jsonPath("$.editRemainingMs").value(window().toMillis()))
                .andExpect(jsonPath("$.savedItemId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        long id = ((Number) JsonPath.read(body, "$.id")).longValue();
        TestDiary.write(mvc, pair.a(), "Trang hai")
                .andExpect(header().string("Location", "/api/diary-entries/" + (id + 1)));
        assertThat(jdbc.queryForObject("SELECT author_id FROM diary_entry WHERE id = ?", Long.class, id))
                .isEqualTo(an);
        assertThat(jdbc.queryForObject("SELECT couple_id FROM diary_entry WHERE id = ?", Long.class, id))
                .isEqualTo(pair.coupleId());
        assertThat(jdbc.queryForObject("SELECT written_at FROM diary_entry WHERE id = ?", LocalDateTime.class, id))
                .isEqualTo(TestPairing.utc(now));
        assertThat(TestDiary.publishAtOf(jdbc, id)).isEqualTo(now.plus(window()));
    }

    @Test
    void BR_DI_1_bothWriteOnOneTimeline() throws Exception {
        long fromAn = TestDiary.writeId(mvc, pair.a(), "Của An");
        clock.advance(Duration.ofSeconds(1));
        long fromBinh = TestDiary.writeId(mvc, pair.b(), "Của Bình");
        clock.advance(window());

        TestDiary.timeline(mvc, pair.a())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(fromBinh))
                .andExpect(jsonPath("$.items[0].mine").value(false))
                .andExpect(jsonPath("$.items[0].authorName").value("Bình"))
                .andExpect(jsonPath("$.items[1].id").value(fromAn))
                .andExpect(jsonPath("$.items[1].mine").value(true))
                .andExpect(jsonPath("$.hasMore").value(false));
        TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].mine").value(true))
                .andExpect(jsonPath("$.items[1].authorName").value("An"));
    }

    @Test
    void BR_DI_1_blankRejected() throws Exception {
        for (String blank : new String[] {"", "   \t\n ", " 　"}) {
            TestDiary.write(mvc, pair.a(), blank)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        }

        assertThat(TestDiary.entryCount(jdbc)).isZero();
    }

    @Test
    void BR_DI_1_atMost5000CodePoints() throws Exception {
        TestDiary.write(mvc, pair.a(), "😀".repeat(5000)).andExpect(status().isCreated());

        TestDiary.write(mvc, pair.a(), "a".repeat(5001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.content").value("Tối đa 5000 ký tự."));
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_DI_1_trimmedAndNfcBeforeSaving() throws Exception {
        // "ế" typed as e + two combining marks is 3 code points, 1 character after NFC.
        String decomposed = Normalizer.normalize("ế".repeat(5000), Normalizer.Form.NFD);

        long id = TestDiary.writeId(mvc, pair.a(), "  " + decomposed + "\n ");

        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("ế".repeat(5000));
    }

    @Test
    void BR_DI_1_editValidatedLikeWrite() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Bản đầu");

        TestDiary.edit(mvc, pair.a(), id, "  ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        TestDiary.edit(mvc, pair.a(), id, "a".repeat(5001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Tối đa 5000 ký tự."));
        TestDiary.edit(mvc, pair.a(), id, Normalizer.normalize("  Bản sửa ế ", Normalizer.Form.NFD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Bản sửa ế"));
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Bản sửa ế");
    }

    // --- BR-DI-2: EDITABLE for 5 minutes, seen only by the author, who may edit or withdraw it ---

    @Test
    void BR_DI_2_editablePage_onlyAuthorSeesIt() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Bí mật nho nhỏ");
        clock.advance(Duration.ofMinutes(2));

        TestDiary.timeline(mvc, pair.a())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].editRemainingMs")
                        .value(Duration.ofMinutes(3).toMillis()));
        TestDiary.entry(mvc, pair.a(), id).andExpect(status().isOk());
        TestDiary.timeline(mvc, pair.b())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.entry(mvc, pair.b(), id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void BR_DI_2_authorEditsWithinWindow() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Bản đầu");
        clock.advance(Duration.ofMinutes(4));
        Instant editedAt = clock.instant();

        TestDiary.edit(mvc, pair.a(), id, "Bản sửa")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.content").value("Bản sửa"))
                .andExpect(jsonPath("$.editRemainingMs")
                        .value(Duration.ofMinutes(1).toMillis()));

        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Bản sửa");
        assertThat(jdbc.queryForObject("SELECT updated_at FROM diary_entry WHERE id = ?", LocalDateTime.class, id))
                .isEqualTo(TestPairing.utc(editedAt));
    }

    @Test
    void BR_DI_2_authorWithdrawsWithinWindow_goneForGood() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Viết vội");
        clock.advance(Duration.ofMinutes(4));

        TestDiary.withdraw(mvc, pair.a(), id).andExpect(status().isNoContent());

        assertThat(TestDiary.entryCount(jdbc)).isZero();
        TestDiary.entry(mvc, pair.a(), id).andExpect(status().isNotFound());
        clock.advance(window());
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(0));
    }

    /** SPEC §7.1: the partner's EDITABLE page answers exactly like a page that does not exist. */
    @Test
    void BR_DI_2_partnerTouchingEditablePage_404SameAsMissing() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Chưa cho xem");
        long missing = id + 1000;

        String editable = notFoundBody(TestDiary.edit(mvc, pair.b(), id, "Sửa trộm"));
        String withdrawEditable = notFoundBody(TestDiary.withdraw(mvc, pair.b(), id));
        String readEditable = notFoundBody(TestDiary.entry(mvc, pair.b(), id));

        assertThat(editable)
                .isEqualTo(withdrawEditable)
                .isEqualTo(readEditable)
                .isEqualTo(notFoundBody(TestDiary.edit(mvc, pair.b(), missing, "Sửa trộm")))
                .isEqualTo(notFoundBody(TestDiary.withdraw(mvc, pair.b(), missing)))
                .isEqualTo(notFoundBody(TestDiary.entry(mvc, pair.b(), missing)));
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Chưa cho xem");
    }

    // --- BR-DI-3: PUBLISHED from writtenAt + 5 minutes; nobody edits or deletes it ---

    @Test
    void BR_DI_3_editBoundary() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Bản đầu");

        clock.advance(window().minus(MICRO));
        TestDiary.edit(mvc, pair.a(), id, "Kịp sửa").andExpect(status().isOk());

        clock.advance(MICRO);
        TestDiary.edit(mvc, pair.a(), id, "Muộn rồi")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DIARY_EDIT_WINDOW_CLOSED"))
                .andExpect(jsonPath("$.message")
                        .value("Trang nhật ký chỉ sửa được trong 5 phút đầu sau khi viết."
                                + " Trang này đã qua thời gian đó nên không thể sửa nữa."));

        clock.advance(MICRO);
        TestDiary.edit(mvc, pair.a(), id, "Muộn hơn")
                .andExpect(jsonPath("$.code").value("DIARY_EDIT_WINDOW_CLOSED"));
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Kịp sửa");
    }

    @Test
    void BR_DI_3_withdrawBoundary() throws Exception {
        long early = TestDiary.writeId(mvc, pair.a(), "Thu hồi kịp");
        long late = TestDiary.writeId(mvc, pair.a(), "Thu hồi muộn");

        clock.advance(window().minus(MICRO));
        TestDiary.withdraw(mvc, pair.a(), early).andExpect(status().isNoContent());

        clock.advance(MICRO);
        TestDiary.withdraw(mvc, pair.a(), late)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DIARY_EDIT_WINDOW_CLOSED"))
                .andExpect(jsonPath("$.message")
                        .value("Trang nhật ký chỉ thu hồi được trong 5 phút đầu sau khi viết."
                                + " Trang này đã qua thời gian đó nên không thể thu hồi nữa."));

        clock.advance(MICRO);
        TestDiary.withdraw(mvc, pair.a(), late).andExpect(jsonPath("$.code").value("DIARY_EDIT_WINDOW_CLOSED"));
        assertThat(TestDiary.contentOf(jdbc, late)).isEqualTo("Thu hồi muộn");
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_DI_3_partnerSeesPageExactlyFromFiveMinutes() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Gửi Bình");

        clock.advance(window().minus(MICRO));
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(0));
        TestDiary.entry(mvc, pair.b(), id).andExpect(status().isNotFound());

        clock.advance(MICRO);
        String view = TestDiary.entry(mvc, pair.b(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$.authorName").value("An"))
                .andExpect(jsonPath("$.content").value("Gửi Bình"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items[0].id").value(id));

        clock.advance(MICRO);
        TestDiary.timeline(mvc, pair.b()).andExpect(jsonPath("$.items.length()").value(1));
        // Only what the partner may see: no deadline, no ids of people, no e-mail.
        Map<String, Object> fields = JsonPath.read(view, "$");
        assertThat(fields).containsOnlyKeys("id", "mine", "authorName", "content", "writtenAt", "state");
        assertThat(fields).containsEntry("state", "PUBLISHED");
        assertThat(view).doesNotContain("@mail.com");
    }

    @Test
    void BR_DI_3_ownPublishedPage_hasNoEditDeadline() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Đã đóng băng");
        clock.advance(window());

        TestDiary.entry(mvc, pair.a(), id)
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.editableUntil").doesNotExist())
                .andExpect(jsonPath("$.editRemainingMs").doesNotExist())
                .andExpect(jsonPath("$.savedItemId").doesNotExist());
    }

    @Test
    void BR_DI_3_partnerPublishedPage_403NotAuthor() throws Exception {
        long id = TestDiary.writeId(mvc, pair.a(), "Của An");
        clock.advance(window());

        TestDiary.edit(mvc, pair.b(), id, "Bình sửa")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHOR"));
        TestDiary.withdraw(mvc, pair.b(), id)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHOR"));
        assertThat(TestDiary.contentOf(jdbc, id)).isEqualTo("Của An");
    }

    @Test
    void BR_DI_3_otherCouplesPage_404() throws Exception {
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");
        long chi = TestPairing.userId(jdbc, "chi@mail.com");
        long theirs = TestDiary.insertEntry(jdbc, other.coupleId(), chi, "Của cặp khác", clock.instant());
        clock.advance(window());

        TestDiary.entry(mvc, pair.a(), theirs).andExpect(status().isNotFound());
        TestDiary.edit(mvc, pair.a(), theirs, "Xâm nhập").andExpect(status().isNotFound());
        TestDiary.withdraw(mvc, pair.a(), theirs).andExpect(status().isNotFound());
        TestDiary.timeline(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(0));
        assertThat(TestDiary.contentOf(jdbc, theirs)).isEqualTo("Của cặp khác");
    }

    // --- BR-DI-6: newest first, pages of limits.page-size ---

    @Test
    void BR_DI_6_newestFirst_pagedBy20() throws Exception {
        Instant start = clock.instant().minus(Duration.ofDays(1));
        List<Long> ids = new ArrayList<>(); // oldest first
        for (int i = 0; i < 21; i++) {
            // Two pages share each timestamp, so the id breaks ties; authors alternate.
            Instant writtenAt = start.plus(Duration.ofMinutes(i / 2));
            ids.add(TestDiary.insertEntry(jdbc, pair.coupleId(), i % 2 == 0 ? an : binh, "Trang " + i, writtenAt));
        }
        List<Long> newestFirst = ids.reversed();

        String first = TestDiary.timeline(mvc, pair.b())
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Number> firstIds = JsonPath.read(first, "$.items[*].id");
        String cursor = JsonPath.read(first, "$.nextCursor");
        String second = TestDiary.timeline(mvc, pair.b(), cursor)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Number> secondIds = JsonPath.read(second, "$.items[*].id");

        List<Long> all = new ArrayList<>();
        firstIds.forEach(n -> all.add(n.longValue()));
        secondIds.forEach(n -> all.add(n.longValue()));
        assertThat(all).containsExactlyElementsOf(newestFirst);
    }

    /** A page of the partner turning PUBLISHED later still sits at its written time, below newer pages. */
    @Test
    void BR_DI_6_orderedByWrittenTime_notByWhenItBecameVisible() throws Exception {
        long fromBinh = TestDiary.writeId(mvc, pair.b(), "Bình viết trước");
        clock.advance(Duration.ofMinutes(1));
        long fromAn = TestDiary.writeId(mvc, pair.a(), "An viết sau");
        clock.advance(Duration.ofMinutes(4)); // Bình's page is PUBLISHED now, An's still EDITABLE

        TestDiary.timeline(mvc, pair.a())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(fromAn))
                .andExpect(jsonPath("$.items[1].id").value(fromBinh));
    }

    @Test
    void BR_DI_6_malformedCursor_400() throws Exception {
        TestDiary.timeline(mvc, pair.a(), "không-phải-con-trỏ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.cursor").value("Con trỏ phân trang không hợp lệ."));
    }

    // --- BR-BR-2: PAUSED reads, does not write (not even an EDITABLE page) ---

    @Test
    void BR_BR_2_paused_readAllowed_writeEditWithdraw409() throws Exception {
        long editable = TestDiary.writeId(mvc, pair.a(), "Còn sửa được");
        TestPairing.pause(jdbc, pair.coupleId(), binh, clock.instant());

        TestDiary.timeline(mvc, pair.a())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(editable));
        TestDiary.entry(mvc, pair.a(), editable).andExpect(status().isOk());
        expectPaused(TestDiary.write(mvc, pair.a(), "Trang mới"));
        expectPaused(TestDiary.edit(mvc, pair.a(), editable, "Sửa"));
        expectPaused(TestDiary.withdraw(mvc, pair.a(), editable));
        assertThat(TestDiary.contentOf(jdbc, editable)).isEqualTo("Còn sửa được");
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    // --- Who may call (SPEC 5, §7.1) ---

    @Test
    void notPaired_allEndpoints_403NotInCouple() throws Exception {
        Browser single = TestPairing.register(mvc, "mot@mail.com", "Một mình");
        long id = TestDiary.writeId(mvc, pair.a(), "Của An");

        expectNotInCouple(TestDiary.timeline(mvc, single));
        expectNotInCouple(TestDiary.entry(mvc, single, id));
        expectNotInCouple(TestDiary.write(mvc, single, "Chào"));
        expectNotInCouple(TestDiary.edit(mvc, single, id, "Chào"));
        expectNotInCouple(TestDiary.withdraw(mvc, single, id));
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    @Test
    void unauthenticated_401() throws Exception {
        mvc.perform(get("/api/diary-entries"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void missingCsrf_403() throws Exception {
        mvc.perform(pair.a()
                        .apply(post("/api/diary-entries"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TestAccounts.json("content", "Chào")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(TestDiary.entryCount(jdbc)).isZero();
    }

    private Duration window() {
        return properties.editWindow();
    }

    private static String notFoundBody(ResultActions actions) throws Exception {
        return actions.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString();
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
