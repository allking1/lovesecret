package com.project.lovesecret.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestSecrets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SPEC 5.6 before opening, through the API: writing (BR-SC-1, BR-SC-14), sealing (BR-SC-2), editing (BR-SC-3),
 * changing the price (BR-SC-4), withdrawing (BR-SC-5), deleting (BR-SC-13), who sees what (SPEC §7.1), the two lists
 * and the couple rules (SPEC 5, BR-BR-2). An ("a") writes, Bình ("b") is the reader, unless said otherwise.
 */
@IntegrationTest
class SecretApiTest {

    private static final String CONTENT = "Hôm qua mình hơi giận.";
    private static final String PRICE_RANGE = "Hãy đặt giá từ 1 đến 1000 sao.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    Pair pair;
    long an;
    long binh;

    @BeforeEach
    void pairUp() throws Exception {
        pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = TestPairing.userId(jdbc, "an@mail.com");
        binh = TestPairing.userId(jdbc, "binh@mail.com");
    }

    // --- BR-SC-1, BR-SC-14: writing ---

    @Test
    void BR_SC_1_write_createsPrivateSecret_storedNormalized() throws Exception {
        String body = TestSecrets.write(mvc, pair.a(), "  Chuyện hôm qua  ", "  " + CONTENT + "  ")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", Matchers.matchesPattern("/api/secrets/\\d+")))
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.status").value("PRIVATE"))
                .andExpect(jsonPath("$.title").value("Chuyện hôm qua"))
                .andExpect(jsonPath("$.content").value(CONTENT))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Map<String, Object> secret = JsonPath.read(body, "$");
        assertThat(secret).containsOnlyKeys("id", "mine", "title", "content", "status", "createdAt", "updatedAt");
        Map<String, Object> row = jdbc.queryForMap("SELECT couple_id, author_id, title, content, status FROM secret");
        assertThat(row)
                .containsEntry("couple_id", pair.coupleId())
                .containsEntry("author_id", an)
                .containsEntry("title", "Chuyện hôm qua")
                .containsEntry("content", CONTENT)
                .containsEntry("status", "PRIVATE");
    }

    @Test
    void BR_SC_14_titleMissingEmptyOrOnlySpaces_meansNoTitle() throws Exception {
        for (String title : new String[] {null, "", "   ", " "}) {
            TestSecrets.write(mvc, pair.a(), title, CONTENT)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.title").doesNotExist());
        }

        assertThat(jdbc.queryForList("SELECT title FROM secret", String.class)).containsOnlyNulls();
    }

    @Test
    void BR_SC_1_BR_SC_14_lengthsAndRequiredContent() throws Exception {
        TestSecrets.write(mvc, pair.a(), "a".repeat(101), CONTENT)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.title").value("Tối đa 100 ký tự."));
        for (String content : new String[] {"", "   "}) {
            TestSecrets.write(mvc, pair.a(), null, content)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        }
        TestSecrets.writeRaw(mvc, pair.a(), "{\"title\": \"Chỉ có tiêu đề\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        TestSecrets.write(mvc, pair.a(), null, "a".repeat(10_001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Tối đa 10000 ký tự."));
        assertThat(TestSecrets.count(jdbc)).isZero();

        // The most allowed, counted as characters (an emoji is one).
        TestSecrets.write(mvc, pair.a(), "💛" + "a".repeat(99), "💛" + "a".repeat(9_999))
                .andExpect(status().isCreated());
    }

    // --- BR-SC-1, SPEC §7.1: the partner does not know a PRIVATE Secret exists ---

    @Test
    void BR_SC_1_partnersPrivateSecret_looksMissingEverywhere() throws Exception {
        long id = TestSecrets.writeId(mvc, pair.a(), "Bí mật nhỏ", CONTENT);
        long missing = id + 1000;

        TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        String body = notFoundBody(TestSecrets.get(mvc, pair.b(), id));
        assertThat(List.of(
                        notFoundBody(TestSecrets.edit(mvc, pair.b(), id, "{\"content\": \"Sửa trộm\"}")),
                        notFoundBody(TestSecrets.setPrice(mvc, pair.b(), id, 1)),
                        notFoundBody(TestSecrets.withdraw(mvc, pair.b(), id)),
                        notFoundBody(TestSecrets.open(mvc, pair.b(), id, 1)),
                        notFoundBody(TestSecrets.delete(mvc, pair.b(), id)),
                        notFoundBody(TestSecrets.save(mvc, pair.b(), id)),
                        notFoundBody(TestSecrets.get(mvc, pair.b(), missing)),
                        notFoundBody(TestSecrets.edit(mvc, pair.b(), missing, "{\"content\": \"Sửa trộm\"}")),
                        notFoundBody(TestSecrets.open(mvc, pair.b(), missing, 1)),
                        notFoundBody(TestSecrets.save(mvc, pair.b(), missing))))
                .allSatisfy(other -> assertThat(other).isEqualTo(body));
        assertThat(TestSecrets.row(jdbc, id)).containsEntry("content", CONTENT).containsEntry("status", "PRIVATE");

        TestSecrets.list(mvc, pair.a(), "me")
                .andExpect(jsonPath("$.items[0].id").value(id));
    }

    @Test
    void anotherCouplesSecret_looksMissing() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), "Của cặp khác", CONTENT, 3);
        Pair others = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");

        notFoundBody(TestSecrets.get(mvc, others.a(), id));
        notFoundBody(TestSecrets.open(mvc, others.a(), id, 3));
        TestSecrets.list(mvc, others.a(), "partner")
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    // --- BR-SC-2: sealing ---

    @Test
    void BR_SC_2_sealed_partnerSeesTitleAndPriceButNoContent() throws Exception {
        long id = TestSecrets.writeId(mvc, pair.a(), "Chuyện hôm qua", CONTENT);

        TestSecrets.setPrice(mvc, pair.a(), id, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SEALED"))
                .andExpect(jsonPath("$.price").value(5))
                .andExpect(jsonPath("$.sealedAt").exists())
                .andExpect(jsonPath("$.content").value(CONTENT));

        String one = TestSecrets.get(mvc, pair.b(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$.status").value("SEALED"))
                .andExpect(jsonPath("$.title").value("Chuyện hôm qua"))
                .andExpect(jsonPath("$.price").value(5))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Map<String, Object> seen = JsonPath.read(one, "$");
        assertThat(seen).containsOnlyKeys("id", "mine", "status", "title", "price", "sealedAt");
        String list = TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Map<String, Object> listed = JsonPath.read(list, "$.items[0]");
        assertThat(listed).isEqualTo(seen);
        assertThat(one + list).doesNotContain(CONTENT);
        assertThat(notificationCount()).isZero(); // BR-NT-3: sealing notifies no one
    }

    @Test
    void BR_SC_2_priceIsAWholeNumberFromOneToTheMaximum() throws Exception {
        long id = TestSecrets.writeId(mvc, pair.a(), null, CONTENT);

        for (String body :
                List.of("{\"price\": 0}", "{\"price\": -3}", "{\"price\": 1001}", "{}", "{\"price\": null}")) {
            TestSecrets.setPriceRaw(mvc, pair.a(), id, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fields.price").value(PRICE_RANGE));
        }
        TestSecrets.setPriceRaw(mvc, pair.a(), id, "{\"price\": 2.7}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.price").value("Ô này cần một số nguyên, không có phần thập phân."));
        assertThat(TestSecrets.statusOf(jdbc, id)).isEqualTo("PRIVATE");

        TestSecrets.setPrice(mvc, pair.a(), id, 1000)
                .andExpect(jsonPath("$.price").value(1000));
        TestSecrets.setPrice(mvc, pair.a(), id, 1).andExpect(jsonPath("$.price").value(1));
    }

    // --- BR-SC-3, BR-SC-14: editing before opening ---

    @Test
    void BR_SC_3_editContentWhilePrivate_titleKeptWhenLeftOut() throws Exception {
        long id = TestSecrets.writeId(mvc, pair.a(), "Tiêu đề", CONTENT);

        TestSecrets.edit(mvc, pair.a(), id, "{\"content\": \"  Đã nghĩ lại  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Tiêu đề"))
                .andExpect(jsonPath("$.content").value("Đã nghĩ lại"))
                .andExpect(jsonPath("$.status").value("PRIVATE"));
    }

    @Test
    void BR_SC_3_editWhileSealed_priceAndPartnerViewUnchanged() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), "Tiêu đề", CONTENT, 5);
        clock.advance(Duration.ofMinutes(1));

        TestSecrets.edit(mvc, pair.a(), id, "{\"title\": \"Tiêu đề mới\", \"content\": \"Nội dung mới\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SEALED"))
                .andExpect(jsonPath("$.price").value(5))
                .andExpect(jsonPath("$.content").value("Nội dung mới"));

        String seen = TestSecrets.get(mvc, pair.b(), id)
                .andExpect(jsonPath("$.title").value("Tiêu đề mới"))
                .andExpect(jsonPath("$.price").value(5))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(seen).doesNotContain("Nội dung mới");
        assertThat(notificationCount()).isZero();
    }

    @Test
    void BR_SC_14_editTitleToSpaces_removesTitle() throws Exception {
        long id = TestSecrets.writeId(mvc, pair.a(), "Tiêu đề", CONTENT);

        TestSecrets.edit(mvc, pair.a(), id, "{\"title\": \"   \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").doesNotExist())
                .andExpect(jsonPath("$.content").value(CONTENT));

        assertThat(TestSecrets.row(jdbc, id).get("title")).isNull();
    }

    @Test
    void BR_SC_3_editValidation_blankContentAndLongTitleRefused() throws Exception {
        long id = TestSecrets.writeId(mvc, pair.a(), "Tiêu đề", CONTENT);

        TestSecrets.edit(mvc, pair.a(), id, "{\"content\": \"  \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.content").value("Không được để trống."));
        TestSecrets.edit(mvc, pair.a(), id, TestAccounts.json("title", "a".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.title").value("Tối đa 100 ký tự."));

        assertThat(TestSecrets.row(jdbc, id)).containsEntry("title", "Tiêu đề").containsEntry("content", CONTENT);
    }

    // --- BR-SC-4: changing the price ---

    @Test
    void BR_SC_4_changePrice_notifiesReader_samePriceChangesNothing() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), "Chuyện hôm qua", CONTENT, 5);

        TestSecrets.setPrice(mvc, pair.a(), id, 8)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(8));

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT user_id, type, content FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst())
                .containsEntry("user_id", binh)
                .containsEntry("type", "SECRET_PRICE_CHANGED")
                .containsEntry("content", "An vừa đổi giá Bí mật “Chuyện hôm qua” thành 8 sao.");
        TestSecrets.get(mvc, pair.b(), id).andExpect(jsonPath("$.price").value(8));

        String updatedBefore = updatedAt(id);
        clock.advance(Duration.ofMinutes(1));
        TestSecrets.setPrice(mvc, pair.a(), id, 8).andExpect(status().isOk());

        assertThat(notificationCount()).isEqualTo(1);
        assertThat(updatedAt(id)).isEqualTo(updatedBefore);
    }

    @Test
    void BR_SC_4_changePriceOfUntitledSecret_notificationSaysASecret() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), null, CONTENT, 5);

        TestSecrets.setPrice(mvc, pair.a(), id, 2).andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                        "SELECT content FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'", String.class))
                .isEqualTo("An vừa đổi giá một Bí mật thành 2 sao.");
    }

    // --- BR-SC-5: withdrawing ---

    @Test
    void BR_SC_5_withdraw_backToPrivate_priceCleared_hiddenAgain() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), "Tiêu đề", CONTENT, 5);

        TestSecrets.withdraw(mvc, pair.a(), id).andExpect(status().isNoContent());

        Map<String, Object> row = TestSecrets.row(jdbc, id);
        assertThat(row).containsEntry("status", "PRIVATE");
        assertThat(row.get("price")).isNull();
        assertThat(row.get("sealed_at")).isNull();
        notFoundBody(TestSecrets.get(mvc, pair.b(), id));
        TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(jsonPath("$.items.length()").value(0));
        TestSecrets.get(mvc, pair.a(), id)
                .andExpect(jsonPath("$.price").doesNotExist())
                .andExpect(jsonPath("$.sealedAt").doesNotExist());
        assertThat(notificationCount()).isZero(); // BR-NT-4
    }

    @Test
    void BR_SC_5_withdrawWhenAlreadyPrivate_succeeds_sealingAgainNeedsAPrice() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), null, CONTENT, 5);
        TestSecrets.withdraw(mvc, pair.a(), id).andExpect(status().isNoContent());

        TestSecrets.withdraw(mvc, pair.a(), id).andExpect(status().isNoContent());

        TestSecrets.setPriceRaw(mvc, pair.a(), id, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.price").value(PRICE_RANGE));
        TestSecrets.setPrice(mvc, pair.a(), id, 9).andExpect(jsonPath("$.price").value(9));
    }

    // --- BR-SC-13: deleting before opening ---

    @Test
    void BR_SC_13_deletePrivateOrSealed_goneForGood() throws Exception {
        long privateOne = TestSecrets.writeId(mvc, pair.a(), null, CONTENT);
        long sealedOne = TestSecrets.sealedId(mvc, pair.a(), null, CONTENT, 4);

        TestSecrets.delete(mvc, pair.a(), privateOne).andExpect(status().isNoContent());
        TestSecrets.delete(mvc, pair.a(), sealedOne).andExpect(status().isNoContent());

        assertThat(TestSecrets.count(jdbc)).isZero();
        notFoundBody(TestSecrets.get(mvc, pair.b(), sealedOne));
        notFoundBody(TestSecrets.get(mvc, pair.a(), sealedOne));
        notFoundBody(TestSecrets.delete(mvc, pair.a(), sealedOne));
        assertThat(notificationCount()).isZero(); // BR-NT-4
    }

    // --- SPEC §7.1: the partner sees a SEALED Secret but may not change it ---

    @Test
    void partnerChangingASealedSecret_403NotAuthor() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), "Tiêu đề", CONTENT, 5);

        expectNotAuthor(TestSecrets.edit(mvc, pair.b(), id, "{\"content\": \"Sửa trộm\"}"));
        expectNotAuthor(TestSecrets.setPrice(mvc, pair.b(), id, 1));
        expectNotAuthor(TestSecrets.withdraw(mvc, pair.b(), id));
        expectNotAuthor(TestSecrets.delete(mvc, pair.b(), id));

        assertThat(TestSecrets.row(jdbc, id))
                .containsEntry("status", "SEALED")
                .containsEntry("price", 5)
                .containsEntry("content", CONTENT);
    }

    // --- Lists ---

    @Test
    void ownList_newestWrittenFirst_everyState() throws Exception {
        long first = TestSecrets.writeId(mvc, pair.a(), "Một", CONTENT);
        clock.advance(Duration.ofMinutes(1));
        long second = TestSecrets.writeId(mvc, pair.a(), "Hai", CONTENT);
        clock.advance(Duration.ofMinutes(1));
        TestSecrets.setPrice(mvc, pair.a(), first, 3); // sealing does not move it in the author's list
        TestSecrets.writeId(mvc, pair.b(), "Của Bình", CONTENT);

        TestSecrets.list(mvc, pair.a(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.items[0].status").value("PRIVATE"))
                .andExpect(jsonPath("$.items[1].id").value(first))
                .andExpect(jsonPath("$.items[1].status").value("SEALED"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void partnerList_mostRecentlySealedFirst_sealingAgainMovesToTop() throws Exception {
        long first = TestSecrets.writeId(mvc, pair.a(), "Một", CONTENT);
        long second = TestSecrets.writeId(mvc, pair.a(), "Hai", CONTENT);
        TestSecrets.setPrice(mvc, pair.a(), second, 2);
        clock.advance(Duration.ofMinutes(1));
        TestSecrets.setPrice(mvc, pair.a(), first, 2);

        TestSecrets.list(mvc, pair.b(), "PARTNER")
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.items[1].id").value(second));

        clock.advance(Duration.ofMinutes(1));
        TestSecrets.withdraw(mvc, pair.a(), second);
        TestSecrets.setPrice(mvc, pair.a(), second, 4);
        clock.advance(Duration.ofMinutes(1));
        TestSecrets.setPrice(mvc, pair.a(), first, 7); // a new price keeps the place

        TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.items[1].id").value(first));
    }

    @Test
    void partnerList_pagedByCursor() throws Exception {
        for (int i = 0; i < 21; i++) {
            TestSecrets.insert(
                    jdbc,
                    pair.coupleId(),
                    an,
                    "Số " + i,
                    CONTENT,
                    "SEALED",
                    1,
                    clock.instant().plusSeconds(i));
        }
        TestSecrets.insert(jdbc, pair.coupleId(), an, "Riêng", CONTENT, "PRIVATE", null, clock.instant());

        String first = TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.items[0].title").value("Số 20"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");

        TestSecrets.list(mvc, pair.b(), "partner", cursor)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Số 0"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void list_unknownAuthor_rejectedOnTheParameter() throws Exception {
        TestSecrets.list(mvc, pair.a(), "everyone")
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.fields.author").value("Giá trị này không được nhận. Chọn một trong: ME, PARTNER."));
    }

    // --- SPEC 5, BR-BR-2: couple rules ---

    @Test
    void BR_BR_2_paused_everyChangeRefused_readingAllowed() throws Exception {
        long own = TestSecrets.sealedId(mvc, pair.a(), "Tiêu đề", CONTENT, 5);
        long other = TestSecrets.sealedId(mvc, pair.b(), "Của Bình", CONTENT, 1);
        TestSecrets.fillWallet(jdbc, pair.coupleId(), an, 5);
        TestPairing.pause(jdbc, pair.coupleId(), binh, clock.instant());

        expectPaused(TestSecrets.write(mvc, pair.a(), null, CONTENT));
        expectPaused(TestSecrets.edit(mvc, pair.a(), own, "{\"content\": \"Khác\"}"));
        expectPaused(TestSecrets.setPrice(mvc, pair.a(), own, 9));
        expectPaused(TestSecrets.withdraw(mvc, pair.a(), own));
        expectPaused(TestSecrets.delete(mvc, pair.a(), own));
        expectPaused(TestSecrets.open(mvc, pair.a(), other, 1));

        assertThat(TestSecrets.row(jdbc, own)).containsEntry("status", "SEALED").containsEntry("price", 5);
        assertThat(TestSecrets.statusOf(jdbc, other)).isEqualTo("SEALED");
        TestSecrets.list(mvc, pair.a(), "me").andExpect(status().isOk());
        TestSecrets.list(mvc, pair.a(), "partner")
                .andExpect(jsonPath("$.items[0].id").value(other));
        TestSecrets.get(mvc, pair.b(), own).andExpect(status().isOk());
    }

    @Test
    void notInCouple_refused() throws Exception {
        Browser single = TestPairing.register(mvc, "chi@mail.com", "Chi");

        TestSecrets.write(mvc, single, null, CONTENT)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestSecrets.list(mvc, single, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
    }

    private String updatedAt(long id) {
        return jdbc.queryForObject("SELECT updated_at FROM secret WHERE id = ?", String.class, id);
    }

    /** Notifications other than the pairing ones {@code TestPairing.pair} creates on the way (BR-NT-3). */
    private int notificationCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'", Integer.class);
    }

    private static String notFoundBody(ResultActions actions) throws Exception {
        return actions.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static void expectNotAuthor(ResultActions actions) throws Exception {
        actions.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHOR"))
                .andExpect(jsonPath("$.message").value("Chỉ người viết mới thay đổi được bài này."));
    }

    private static void expectPaused(ResultActions actions) throws Exception {
        actions.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
    }
}
