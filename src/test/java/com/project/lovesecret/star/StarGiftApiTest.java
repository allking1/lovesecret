package com.project.lovesecret.star;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestStars;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SPEC 5.5 star gifting through the API: giving (BR-SG-1), the daily limit in Asia/Ho_Chi_Minh (BR-SG-2), the
 * wallet (BR-SG-3, BR-SG-7), no taking back (BR-SG-4), history (BR-SG-5, BR-SG-7), the notification (BR-SG-6) and
 * the couple rules (SPEC 5, BR-BR-2). An ("a") gives to Bình ("b") unless said otherwise. The clock starts at
 * 17/11/2026 09:00 in Ho Chi Minh City.
 */
@IntegrationTest
class StarGiftApiTest {

    private static final String LIMIT_REACHED = "Hôm nay bạn đã tặng đủ 10 sao rồi, mai tặng tiếp nhé.";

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

    // --- BR-SG-1: giving ---

    @Test
    void BR_SG_1_give_returnsGiftAndStoresNormalizedMessage() throws Exception {
        String body = TestStars.give(mvc, pair.a(), 3, "  Cảm ơn bữa tối  ")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.matchesPattern("/api/star-gifts/\\d+")))
                .andExpect(jsonPath("$.direction").value("GIVEN"))
                .andExpect(jsonPath("$.amount").value(3))
                .andExpect(jsonPath("$.message").value("Cảm ơn bữa tối"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();

        Map<String, Object> gift = JsonPath.read(body, "$");
        assertThat(gift).containsOnlyKeys("id", "direction", "amount", "message", "createdAt");
        Map<String, Object> row = jdbc.queryForMap("SELECT giver_id, receiver_id, couple_id, message FROM star_gift");
        assertThat(row)
                .containsEntry("giver_id", an)
                .containsEntry("receiver_id", binh)
                .containsEntry("couple_id", pair.coupleId())
                .containsEntry("message", "Cảm ơn bữa tối");
    }

    @Test
    void BR_SG_1_amountBelowOneOrMissing_rejectedOnAmount() throws Exception {
        for (String body : List.of(
                "{\"amount\": 0, \"message\": \"Thương\"}",
                "{\"amount\": -2, \"message\": \"Thương\"}",
                "{\"message\": \"Thương\"}")) {
            TestStars.giveRaw(mvc, pair.a(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fields.amount").value("Hãy chọn ít nhất 1 sao."));
        }
        assertNothingWritten();
    }

    @Test
    void BR_SG_1_fractionOfAStar_rejectedOnAmountNotRounded() throws Exception {
        TestStars.giveRaw(mvc, pair.a(), "{\"amount\": 2.7, \"message\": \"Thương\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.amount").value("Ô này cần một số nguyên, không có phần thập phân."));

        assertNothingWritten();
    }

    @Test
    void BR_SG_1_messageRequiredAndAtMost200Characters() throws Exception {
        for (String message : List.of("", "   ", "a".repeat(201))) {
            TestStars.give(mvc, pair.a(), 1, message)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fields.message").exists());
        }
        TestStars.giveRaw(mvc, pair.a(), "{\"amount\": 1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.message").value("Không được để trống."));
        assertNothingWritten();

        // 200 characters, counted as characters (an emoji is one), is the most allowed.
        TestStars.give(mvc, pair.a(), 1, "💛" + "a".repeat(199)).andExpect(status().isCreated());
    }

    // --- BR-SG-2: at most 10 stars a day, in Asia/Ho_Chi_Minh ---

    @Test
    void BR_SG_2_upToTenADay_thenRefusedWithNothingLeft() throws Exception {
        TestStars.give(mvc, pair.a(), 4, "Một").andExpect(status().isCreated());
        TestStars.give(mvc, pair.a(), 6, "Hai").andExpect(status().isCreated());

        TestStars.give(mvc, pair.a(), 1, "Ba")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("STAR_DAILY_LIMIT"))
                .andExpect(jsonPath("$.message").value(LIMIT_REACHED));
        TestStars.wallet(mvc, pair.a()).andExpect(jsonPath("$.remainingToday").value(0));
    }

    @Test
    void BR_SG_2_moreThanLeft_messageSaysHowManyAreLeft() throws Exception {
        TestStars.give(mvc, pair.a(), 7, "Một").andExpect(status().isCreated());

        TestStars.give(mvc, pair.a(), 5, "Hai")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Hôm nay bạn chỉ còn tặng được 3 sao thôi."));
        TestStars.give(mvc, pair.a(), 3, "Ba").andExpect(status().isCreated());
    }

    @Test
    void BR_SG_2_elevenAtOnce_refusedSayingTenAreLeft() throws Exception {
        TestStars.give(mvc, pair.a(), 11, "Nhiều quá")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Hôm nay bạn chỉ còn tặng được 10 sao thôi."));
    }

    @Test
    void BR_SG_2_refusedGift_countsNothingAndChangesNothing() throws Exception {
        TestStars.give(mvc, pair.a(), 8, "Một").andExpect(status().isCreated());
        int notifications = notificationCount();

        TestStars.give(mvc, pair.a(), 3, "Hai").andExpect(status().isTooManyRequests());

        assertThat(TestStars.starsCounted(jdbc, an)).isEqualTo(8);
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(8, 8);
        assertThat(TestStars.giftCount(jdbc)).isEqualTo(1);
        assertThat(notificationCount()).isEqualTo(notifications);
    }

    @Test
    void BR_SG_2_dayEndsAtMidnightInHoChiMinhCity() throws Exception {
        clock.set(LocalDateTime.of(2026, 11, 17, 23, 59, 59, 999_999_000));
        TestStars.give(mvc, pair.a(), 10, "Cuối ngày").andExpect(status().isCreated());
        TestStars.give(mvc, pair.a(), 1, "Thêm")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value(LIMIT_REACHED));

        clock.set(LocalDateTime.of(2026, 11, 18, 0, 0));
        TestStars.give(mvc, pair.a(), 6, "Ngày mới").andExpect(status().isCreated());

        clock.set(LocalDateTime.of(2026, 11, 18, 0, 0, 0, 1_000));
        TestStars.give(mvc, pair.a(), 5, "Quá")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Hôm nay bạn chỉ còn tặng được 4 sao thôi."));
        TestStars.give(mvc, pair.a(), 4, "Vừa đủ").andExpect(status().isCreated());
    }

    @Test
    void BR_SG_2_unusedStarsDoNotCarryOver() throws Exception {
        TestStars.give(mvc, pair.a(), 3, "Hôm qua").andExpect(status().isCreated());

        clock.advance(Duration.ofDays(1));

        TestStars.wallet(mvc, pair.a()).andExpect(jsonPath("$.remainingToday").value(10));
        TestStars.give(mvc, pair.a(), 11, "Gộp hai ngày")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Hôm nay bạn chỉ còn tặng được 10 sao thôi."));
    }

    // --- BR-SG-3: the receiver's wallet ---

    @Test
    void BR_SG_3_creditsBalanceAndTotalReceivedOfTheReceiverOnly() throws Exception {
        assertThat(TestStars.walletCount(jdbc)).isZero();

        TestStars.give(mvc, pair.a(), 2, "Lần đầu").andExpect(status().isCreated());
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(2, 2);

        TestStars.give(mvc, pair.a(), 5, "Lần hai").andExpect(status().isCreated());
        TestStars.give(mvc, pair.b(), 1, "Đáp lại").andExpect(status().isCreated());

        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(7, 7);
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), an)).containsExactly(1, 1);
        TestStars.wallet(mvc, pair.b())
                .andExpect(jsonPath("$.balance").value(7))
                .andExpect(jsonPath("$.totalReceived").value(7));
    }

    // --- BR-SG-4: no taking back ---

    @Test
    void BR_SG_4_giftCannotBeChangedOrDeleted() throws Exception {
        long id = TestStars.giveId(mvc, pair.a(), 3, "Không lấy lại");

        mvc.perform(pair.a()
                        .apply(patch("/api/star-gifts/" + id))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 1}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(pair.a().apply(delete("/api/star-gifts/" + id)).with(csrf()))
                .andExpect(status().isMethodNotAllowed());

        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(3, 3);
        assertThat(TestStars.giftCount(jdbc)).isEqualTo(1);
    }

    // --- BR-SG-5, BR-SG-7: history ---

    @Test
    void BR_SG_5_receiverSeesGiftsWithMessages_newestFirst() throws Exception {
        TestStars.give(mvc, pair.a(), 1, "Sáng nay").andExpect(status().isCreated());
        clock.advance(Duration.ofMinutes(5));
        TestStars.give(mvc, pair.a(), 2, "Chiều nay").andExpect(status().isCreated());

        // "received" is the default tab
        TestStars.list(mvc, pair.b(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].message").value("Chiều nay"))
                .andExpect(jsonPath("$.items[0].amount").value(2))
                .andExpect(jsonPath("$.items[0].direction").value("RECEIVED"))
                .andExpect(jsonPath("$.items[1].message").value("Sáng nay"))
                .andExpect(jsonPath("$.hasMore").value(false));
        TestStars.list(mvc, pair.b(), "given")
                .andExpect(jsonPath("$.items.length()").value(0));
        TestStars.list(mvc, pair.a(), "received")
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void BR_SG_5_pagedByTwenty_tiesOnTimeOrderedById() throws Exception {
        Instant base = clock.instant();
        for (int i = 0; i < 19; i++) {
            TestStars.insertGift(jdbc, pair.coupleId(), an, binh, 1, "Sao " + i, base.plusSeconds(i));
        }
        Instant tie = base.plusSeconds(100);
        long older = TestStars.insertGift(jdbc, pair.coupleId(), an, binh, 1, "Cùng lúc 1", tie);
        long newer = TestStars.insertGift(jdbc, pair.coupleId(), an, binh, 1, "Cùng lúc 2", tie);

        String first = TestStars.list(mvc, pair.b(), "received")
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.items[0].id").value(newer))
                .andExpect(jsonPath("$.items[1].id").value(older))
                .andExpect(jsonPath("$.items[19].message").value("Sao 1"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");

        TestStars.list(mvc, pair.b(), "received", cursor)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].message").value("Sao 0"))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void BR_SG_5_unknownDirection_rejectedOnItsField() throws Exception {
        TestStars.list(mvc, pair.b(), "sideways")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.direction")
                        .value("Giá trị này không được nhận. Chọn một trong: RECEIVED, GIVEN."));
    }

    @Test
    void BR_SG_7_giverSeesGivenGifts_andOneGiftFromBothSides() throws Exception {
        long id = TestStars.giveId(mvc, pair.a(), 4, "Của An");
        TestStars.give(mvc, pair.b(), 1, "Của Bình").andExpect(status().isCreated());

        TestStars.list(mvc, pair.a(), "GIVEN")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].direction").value("GIVEN"));
        TestStars.get(mvc, pair.a(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.direction").value("GIVEN"));
        TestStars.get(mvc, pair.b(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.direction").value("RECEIVED"))
                .andExpect(jsonPath("$.message").value("Của An"));
    }

    @Test
    void BR_SG_7_walletIsOwnOnly_withStarsLeftToday() throws Exception {
        TestStars.wallet(mvc, pair.a())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.totalReceived").value(0))
                .andExpect(jsonPath("$.remainingToday").value(10))
                .andExpect(jsonPath("$.dailyLimit").value(10));

        TestStars.give(mvc, pair.a(), 3, "Cho Bình").andExpect(status().isCreated());

        String body = TestStars.wallet(mvc, pair.a())
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.totalReceived").value(0))
                .andExpect(jsonPath("$.remainingToday").value(7))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Map<String, Object> wallet = JsonPath.read(body, "$");
        assertThat(wallet).containsOnlyKeys("balance", "totalReceived", "remainingToday", "dailyLimit");
        TestStars.wallet(mvc, pair.b())
                .andExpect(jsonPath("$.balance").value(3))
                .andExpect(jsonPath("$.remainingToday").value(10));
    }

    @Test
    void BR_SG_7_giftOfAnotherCouple_isNotFound() throws Exception {
        long id = TestStars.giveId(mvc, pair.a(), 2, "Riêng tư");
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");

        TestStars.get(mvc, other.a(), id).andExpect(status().isNotFound());
        TestStars.get(mvc, other.b(), id).andExpect(status().isNotFound());
        TestStars.list(mvc, other.b(), "received")
                .andExpect(jsonPath("$.items.length()").value(0));
        TestStars.get(mvc, pair.a(), id + 1000).andExpect(status().isNotFound());
    }

    // --- BR-SG-6: notification ---

    @Test
    void BR_SG_6_receiverIsNotified_giverIsNot() throws Exception {
        TestStars.give(mvc, pair.a(), 3, "Cảm ơn bữa tối").andExpect(status().isCreated());

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT user_id, type, content FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst())
                .containsEntry("user_id", binh)
                .containsEntry("type", "STAR_GIFT_RECEIVED")
                .containsEntry("content", "An vừa tặng bạn 3 sao: “Cảm ơn bữa tối”");
    }

    // --- SPEC 5, BR-BR-2: couple rules ---

    @Test
    void BR_BR_2_paused_givingRefused_readingAllowed() throws Exception {
        TestStars.give(mvc, pair.a(), 2, "Trước khi tạm ngưng").andExpect(status().isCreated());
        TestPairing.pause(jdbc, pair.coupleId(), an, clock.instant());

        TestStars.give(mvc, pair.a(), 1, "Trong lúc tạm ngưng")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        TestStars.give(mvc, pair.b(), 1, "Trong lúc tạm ngưng")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));

        assertThat(TestStars.giftCount(jdbc)).isEqualTo(1);
        assertThat(TestStars.starsCounted(jdbc, an)).isEqualTo(2);
        assertThat(TestStars.starsCounted(jdbc, binh)).isZero();
        assertThat(TestStars.walletOf(jdbc, pair.coupleId(), binh)).containsExactly(2, 2);
        TestStars.wallet(mvc, pair.b())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(2));
        TestStars.list(mvc, pair.b(), "received")
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void notInCouple_givingAndReadingRefused() throws Exception {
        Browser single = TestPairing.register(mvc, "chi@mail.com", "Chi");

        TestStars.give(mvc, single, 1, "Cho ai?")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestStars.wallet(mvc, single)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestStars.list(mvc, single, null).andExpect(status().isForbidden());
    }

    private void assertNothingWritten() {
        assertThat(TestStars.giftCount(jdbc)).isZero();
        assertThat(TestStars.walletCount(jdbc)).isZero();
        assertThat(TestStars.starsCounted(jdbc, an)).isZero();
        assertThat(notificationCount()).isZero();
    }

    /** Notifications other than the pairing ones {@code TestPairing.pair} creates on the way (BR-NT-3). */
    private int notificationCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE type NOT LIKE 'PAIR_REQUEST%'", Integer.class);
    }
}
