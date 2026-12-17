package com.project.lovesecret.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestSaved;
import com.project.lovesecret.support.TestSecrets;
import com.project.lovesecret.support.TestStars;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SPEC 5.6 opening and after, through the API: opening with enough stars (BR-SC-6, BR-SC-7), the price the reader saw
 * (BR-SC-8), the author's notification (BR-SC-9), nothing changes afterwards (BR-SC-10), saving (BR-SC-11, BR-SV-1)
 * and deleting with or without a saved copy (BR-SC-12), and the couple rules (BR-BR-2). An ("a") writes, Bình ("b")
 * opens.
 */
@IntegrationTest
class SecretOpenApiTest {

    private static final String TITLE = "Chuyện hôm qua";
    private static final String CONTENT = "Hôm qua mình hơi giận.";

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

    // --- BR-SC-6, BR-SC-7, BR-SC-9: opening ---

    @Test
    void BR_SC_7_open_spendsExactlyThePrice_totalReceivedUnchanged() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 10);
        Instant written = clock.instant();
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 4);
        clock.advance(Duration.ofHours(1));

        String body = TestSecrets.open(mvc, pair.b(), id, 4)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$.status").value("OPENED"))
                .andExpect(jsonPath("$.title").value(TITLE))
                .andExpect(jsonPath("$.content").value(CONTENT))
                .andExpect(jsonPath("$.price").value(4))
                .andExpect(jsonPath("$.writtenAt").value(written.toString()))
                .andExpect(jsonPath("$.openedAt").value(clock.instant().toString()))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Map<String, Object> opened = JsonPath.read(body, "$");
        assertThat(opened)
                .containsOnlyKeys("id", "mine", "status", "title", "content", "price", "writtenAt", "openedAt");
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(6, 10);
        assertThat(TestSecrets.row(jdbc, id)).containsEntry("status", "OPENED").containsEntry("price", 4);
        TestStars.wallet(mvc, pair.b()).andExpect(jsonPath("$.balance").value(6));
    }

    @Test
    void BR_SC_9_open_notifiesTheAuthorOnly() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 4);
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 4);

        TestSecrets.open(mvc, pair.b(), id, 4).andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT user_id, type, content FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst())
                .containsEntry("user_id", an)
                .containsEntry("type", "SECRET_OPENED")
                .containsEntry("content", "Bình vừa mở Bí mật “Chuyện hôm qua” của bạn.");
    }

    @Test
    void BR_SC_6_exactlyEnoughStars_opens_walletEmpty() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 7);
        long id = TestSecrets.sealedId(mvc, pair.a(), null, CONTENT, 7);

        TestSecrets.open(mvc, pair.b(), id, 7)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").doesNotExist());

        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(0, 7);
        assertThat(jdbc.queryForObject(
                        "SELECT content FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'", String.class))
                .isEqualTo("Bình vừa mở một Bí mật của bạn.");
    }

    @Test
    void BR_SC_6_tooFewStars_refusedWithWhatIsMissing_nothingChanges() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 3);
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 10);

        TestSecrets.open(mvc, pair.b(), id, 10)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_STARS"))
                .andExpect(jsonPath("$.message").value("Bạn có 3 sao, cần thêm 7 sao nữa để mở Bí mật này."));

        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(3, 3);
        assertThat(TestSecrets.statusOf(jdbc, id)).isEqualTo("SEALED");
        assertThat(notificationCount()).isZero();
    }

    @Test
    void BR_SC_6_noWalletYet_hasZeroStars() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 2);

        TestSecrets.open(mvc, pair.b(), id, 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_STARS"))
                .andExpect(jsonPath("$.message").value("Bạn có 0 sao, cần thêm 2 sao nữa để mở Bí mật này."));

        assertThat(TestStars.walletCount(jdbc)).isZero();
        assertThat(TestSecrets.statusOf(jdbc, id)).isEqualTo("SEALED");
    }

    @Test
    void BR_SC_6_starsFromGifts_openTheSecret() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 3);
        TestStars.give(mvc, pair.a(), 3, "Cho Bình mở").andExpect(status().isCreated());

        TestSecrets.open(mvc, pair.b(), id, 3).andExpect(status().isOk());

        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(0, 3);
    }

    // --- BR-SC-8: the price the reader saw ---

    @Test
    void BR_SC_8_priceChanged_refusedWithNewPrice_nothingSpent() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 20);
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);
        TestSecrets.setPrice(mvc, pair.a(), id, 7);

        TestSecrets.open(mvc, pair.b(), id, 5)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SECRET_PRICE_CHANGED"))
                .andExpect(jsonPath("$.message").value("Giá vừa đổi thành 7 sao. Xem lại rồi mở nhé."));
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(20, 20);
        assertThat(TestSecrets.statusOf(jdbc, id)).isEqualTo("SEALED");

        TestSecrets.open(mvc, pair.b(), id, 7).andExpect(status().isOk());
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(13, 20);
    }

    @Test
    void BR_SC_8_withdrawnOrDeleted_looksMissing_nothingSpent() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 20);
        long withdrawn = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);
        long deleted = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);
        TestSecrets.withdraw(mvc, pair.a(), withdrawn);
        TestSecrets.delete(mvc, pair.a(), deleted);

        expectNotFound(TestSecrets.open(mvc, pair.b(), withdrawn, 5));
        expectNotFound(TestSecrets.open(mvc, pair.b(), deleted, 5));

        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(20, 20);
    }

    @Test
    void BR_SC_7_openingTwice_spendsOnce_secondAnswersTheSame() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 20);
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);
        String first =
                TestSecrets.open(mvc, pair.b(), id, 5).andReturn().getResponse().getContentAsString();
        clock.advance(Duration.ofMinutes(1));

        String second = TestSecrets.open(mvc, pair.b(), id, 5)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(15, 20);
        assertThat(notificationCount()).isEqualTo(1);
    }

    @Test
    void openingOnesOwnSecret_403() throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), an, 20);
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);

        TestSecrets.open(mvc, pair.a(), id, 5)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(TestSecrets.statusOf(jdbc, id)).isEqualTo("SEALED");
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), an)).containsExactly(20, 20);
    }

    @Test
    void BR_SC_8_openWithoutThePriceSeen_rejectedOnPrice() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);

        for (String body : List.of("{}", "{\"price\": 0}")) {
            TestSecrets.openRaw(mvc, pair.b(), id, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fields.price").value("Hãy gửi kèm giá Bí mật bạn đang thấy."));
        }
    }

    // --- BR-SC-10: nothing changes once opened ---

    @Test
    void BR_SC_10_afterOpening_editPriceAndWithdrawRefused_eachNamed() throws Exception {
        long id = openedSecret(5);

        expectAlreadyOpened(
                TestSecrets.edit(mvc, pair.a(), id, "{\"content\": \"Khác\"}"),
                "Bí mật này đã được mở nên không sửa được nữa.");
        expectAlreadyOpened(
                TestSecrets.setPrice(mvc, pair.a(), id, 1), "Bí mật này đã được mở nên không đổi giá được nữa.");
        expectAlreadyOpened(
                TestSecrets.withdraw(mvc, pair.a(), id), "Bí mật này đã được mở nên không rút lại được nữa.");

        assertThat(TestSecrets.row(jdbc, id))
                .containsEntry("status", "OPENED")
                .containsEntry("price", 5)
                .containsEntry("content", CONTENT);
    }

    @Test
    void BR_SC_10_authorSeesOpened_withoutKnowingIfSaved() throws Exception {
        long id = openedSecret(5);
        TestSecrets.save(mvc, pair.b(), id).andExpect(status().isCreated());

        String body = TestSecrets.get(mvc, pair.a(), id)
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.status").value("OPENED"))
                .andExpect(jsonPath("$.price").value(5))
                .andExpect(jsonPath("$.openedAt").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();

        Map<String, Object> seen = JsonPath.read(body, "$");
        assertThat(seen)
                .containsOnlyKeys(
                        "id",
                        "mine",
                        "title",
                        "content",
                        "status",
                        "price",
                        "createdAt",
                        "updatedAt",
                        "sealedAt",
                        "openedAt");
    }

    // --- BR-SC-11, BR-SV-1: saving ---

    @Test
    void BR_SC_11_saveOpened_copiesTitleContentAndWrittenTime() throws Exception {
        Instant written = clock.instant();
        long id = openedSecret(5);

        long savedId = TestPairing.id(TestSecrets.save(mvc, pair.b(), id)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("SECRET"))
                .andExpect(jsonPath("$.authorName").value("An"))
                .andExpect(jsonPath("$.title").value(TITLE))
                .andExpect(jsonPath("$.content").value(CONTENT))
                .andExpect(jsonPath("$.writtenAt").value(written.toString()))
                .andExpect(jsonPath("$.sourceExists").value(true))
                .andReturn());

        TestSecrets.get(mvc, pair.b(), id).andExpect(jsonPath("$.savedItemId").value(savedId));
        TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(jsonPath("$.items[0].savedItemId").value(savedId));
        TestSecrets.save(mvc, pair.b(), id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_SAVED"));
    }

    @Test
    void BR_SV_1_saveSealed_refusedUntilOpened() throws Exception {
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 5);

        TestSecrets.save(mvc, pair.b(), id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SECRET_NOT_OPENED"))
                .andExpect(jsonPath("$.message").value("Mở Bí mật trước rồi mới lưu được nhé."));

        assertThat(TestSaved.savedCount(jdbc)).isZero();
    }

    @Test
    void BR_SV_1_saveOwnSecret_refused() throws Exception {
        long id = openedSecret(5);

        TestSecrets.save(mvc, pair.a(), id)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CANNOT_SAVE_OWN"));
    }

    // --- BR-SC-12: deleting after opening ---

    @Test
    void BR_SC_12_savedThenDeleted_readerKeepsTheirCopy() throws Exception {
        long id = openedSecret(5);
        long savedId = TestPairing.id(TestSecrets.save(mvc, pair.b(), id).andReturn());

        TestSecrets.delete(mvc, pair.a(), id).andExpect(status().isNoContent());

        expectNotFound(TestSecrets.get(mvc, pair.b(), id));
        expectNotFound(TestSecrets.get(mvc, pair.a(), id));
        TestSaved.item(mvc, pair.b(), savedId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(TITLE))
                .andExpect(jsonPath("$.content").value(CONTENT))
                .andExpect(jsonPath("$.sourceExists").value(false));
        assertThat(notificationCount()).isEqualTo(1); // only the opening, none for deleting (BR-NT-4)
    }

    @Test
    void BR_SC_12_notSavedThenDeleted_goneForBoth() throws Exception {
        long id = openedSecret(5);

        TestSecrets.delete(mvc, pair.a(), id).andExpect(status().isNoContent());

        expectNotFound(TestSecrets.get(mvc, pair.b(), id));
        TestSecrets.list(mvc, pair.b(), "partner")
                .andExpect(jsonPath("$.items.length()").value(0));
        TestSecrets.list(mvc, pair.a(), "me")
                .andExpect(jsonPath("$.items.length()").value(0));
        assertThat(TestSaved.savedCount(jdbc)).isZero();
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(15, 20); // BR-SC-10: no refund
    }

    // --- BR-BR-2: while PAUSED ---

    @Test
    void BR_BR_2_paused_openingRefused_savingAndUnsavingAllowed() throws Exception {
        long opened = openedSecret(5);
        long sealed = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, 2);
        TestPairing.pause(jdbc, pair.coupleId(), an, clock.instant());

        TestSecrets.open(mvc, pair.b(), sealed, 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        TestSecrets.open(mvc, pair.b(), opened, 5)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(15, 20);

        long savedId = TestPairing.id(TestSecrets.save(mvc, pair.b(), opened)
                .andExpect(status().isCreated())
                .andReturn());
        TestSaved.unsave(mvc, pair.b(), savedId).andExpect(status().isNoContent());
        TestSecrets.get(mvc, pair.b(), opened).andExpect(jsonPath("$.content").value(CONTENT));
    }

    /** An's Secret at {@code price}, opened by Bình out of a wallet of 20. */
    private long openedSecret(int price) throws Exception {
        TestSecrets.fillWallet(jdbc, pair.coupleId(), binh, 20);
        long id = TestSecrets.sealedId(mvc, pair.a(), TITLE, CONTENT, price);
        TestSecrets.open(mvc, pair.b(), id, price).andExpect(status().isOk());
        return id;
    }

    /** Notifications other than the pairing ones {@code TestPairing.pair} creates on the way (BR-NT-3). */
    private int notificationCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'", Integer.class);
    }

    private static void expectNotFound(ResultActions actions) throws Exception {
        actions.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    private static void expectAlreadyOpened(ResultActions actions, String message) throws Exception {
        actions.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SECRET_ALREADY_OPENED"))
                .andExpect(jsonPath("$.message").value(message));
    }
}
