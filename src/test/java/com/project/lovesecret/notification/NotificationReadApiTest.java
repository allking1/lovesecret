package com.project.lovesecret.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestNotifications;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestSecrets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Reading notifications (SPEC 5.8 BR-NT-1, BR-NT-4, BR-NT-5): the list, the unread count, marking as read. */
@IntegrationTest
class NotificationReadApiTest {

    private static final int PAGE_SIZE = 20;
    private static final String UP_TO_ID_INVALID =
            "Cần id lớn nhất (số nguyên dương) trong các thông báo đang hiện trên trang.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    private Browser lan;
    private long lanId;

    @BeforeEach
    void onePerson() throws Exception {
        lan = TestPairing.register(mvc, "lan@mail.com", "Lan");
        lanId = TestPairing.userId(jdbc, "lan@mail.com");
    }

    // ---------------------------------------------------------------- list

    @Test
    void BR_NT_5_newestFirst_pagedByCursor() throws Exception {
        Instant start = clock.instant();
        for (int i = 0; i < PAGE_SIZE + 1; i++) {
            TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Thông báo " + i, start.plusSeconds(i));
        }

        MvcResult first = TestNotifications.list(mvc, lan)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(PAGE_SIZE))
                .andExpect(jsonPath("$.items[0].content").value("Thông báo 20"))
                .andExpect(jsonPath("$.items[19].content").value("Thông báo 1"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn();
        String cursor = JsonPath.read(first.getResponse().getContentAsString(), "$.nextCursor");

        TestNotifications.list(mvc, lan, cursor)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].content").value("Thông báo 0"))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void BR_NT_5_sameMoment_newerIdFirst_andTheCursorSplitsThemExactly() throws Exception {
        Instant same = clock.instant();
        for (int i = 0; i < PAGE_SIZE + 2; i++) {
            TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Cùng lúc " + i, same);
        }

        MvcResult first = TestNotifications.list(mvc, lan)
                .andExpect(jsonPath("$.items[0].content").value("Cùng lúc 21"))
                .andReturn();
        String cursor = JsonPath.read(first.getResponse().getContentAsString(), "$.nextCursor");

        TestNotifications.list(mvc, lan, cursor)
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].content").value("Cùng lúc 1"))
                .andExpect(jsonPath("$.items[1].content").value("Cùng lúc 0"));
    }

    @Test
    void BR_NT_1_itemShowsKindSentenceTimeAndReadMark() throws Exception {
        Instant at = clock.instant();
        long id = TestNotifications.insert(jdbc, lanId, "STAR_GIFT_RECEIVED", "Khoa vừa tặng bạn 3 sao", at);

        TestNotifications.list(mvc, lan)
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].type").value("STAR_GIFT_RECEIVED"))
                .andExpect(jsonPath("$.items[0].content").value("Khoa vừa tặng bạn 3 sao"))
                .andExpect(jsonPath("$.items[0].createdAt").value(at.toString()))
                .andExpect(jsonPath("$.items[0].read").value(false));
    }

    @Test
    void BR_NT_5_onlyTheCallersOwnNotifications() throws Exception {
        long khoaId = registerKhoa();
        TestNotifications.insert(jdbc, khoaId, "EVENT_REMINDER", "Của Khoa", clock.instant());

        TestNotifications.list(mvc, lan).andExpect(jsonPath("$.items.length()").value(0));
        TestNotifications.unreadCount(mvc, lan).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void BR_NT_5_badCursor_400OnTheCursorField() throws Exception {
        TestNotifications.list(mvc, lan, "khong-phai-con-tro")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.cursor").exists());
    }

    // ---------------------------------------------------------------- unread count

    @Test
    void BR_NT_5_unreadCount_countsUnreadOnly_andSaysWhenToAskAgain() throws Exception {
        long read = TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Một", clock.instant());
        TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Hai", clock.instant());
        TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Ba", clock.instant());
        TestNotifications.markRead(mvc, lan, read).andExpect(status().isNoContent());

        TestNotifications.unreadCount(mvc, lan)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.pollIntervalMs").value(30_000));
    }

    // ---------------------------------------------------------------- mark one as read

    @Test
    void BR_NT_5_markOne_readInTheList_andAgainKeepsTheFirstReadingTime() throws Exception {
        long id = TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Một", clock.instant());
        long other = TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Hai", clock.instant());

        TestNotifications.markRead(mvc, lan, id).andExpect(status().isNoContent());
        Object firstReading = TestNotifications.readAtOf(jdbc, id);
        clock.advance(Duration.ofMinutes(5));
        TestNotifications.markRead(mvc, lan, id).andExpect(status().isNoContent());

        assertThat(TestNotifications.readAtOf(jdbc, id)).isNotNull().isEqualTo(firstReading);
        assertThat(TestNotifications.readAtOf(jdbc, other)).isNull();
        TestNotifications.list(mvc, lan)
                .andExpect(jsonPath("$.items[0].read").value(false)) // "Hai", newer id
                .andExpect(jsonPath("$.items[1].read").value(true));
    }

    @Test
    void BR_NT_5_someoneElsesNotification_404_exactlyLikeAMissingOne() throws Exception {
        long khoaId = registerKhoa();
        long khoas = TestNotifications.insert(jdbc, khoaId, "EVENT_REMINDER", "Của Khoa", clock.instant());

        String foreign = TestNotifications.markRead(mvc, lan, khoas)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String missing = TestNotifications.markRead(mvc, lan, khoas + 1000)
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(foreign).isEqualTo(missing);
        assertThat(TestNotifications.readAtOf(jdbc, khoas)).isNull();
    }

    // ---------------------------------------------------------------- read all

    @Test
    void BR_NT_5_readAll_upToTheNewestSeen_oneArrivingMeanwhileStaysUnread() throws Exception {
        long older = TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Cũ", clock.instant());
        long seen = TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Mới nhất đã thấy", clock.instant());
        long arriving = TestNotifications.insert(jdbc, lanId, "STAR_GIFT_RECEIVED", "Vừa tới", clock.instant());

        TestNotifications.readAll(mvc, lan, "{\"upToId\": " + seen + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marked").value(2));

        assertThat(TestNotifications.readAtOf(jdbc, older)).isNotNull();
        assertThat(TestNotifications.readAtOf(jdbc, seen)).isNotNull();
        assertThat(TestNotifications.readAtOf(jdbc, arriving)).isNull();
        TestNotifications.unreadCount(mvc, lan).andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void BR_NT_5_readAll_twice_secondChangesNothing_andLeavesOthersAlone() throws Exception {
        long mine = TestNotifications.insert(jdbc, lanId, "EVENT_REMINDER", "Của Lan", clock.instant());
        long khoaId = registerKhoa();
        long khoas = TestNotifications.insert(jdbc, khoaId, "EVENT_REMINDER", "Của Khoa", clock.instant());

        TestNotifications.readAll(mvc, lan, "{\"upToId\": " + khoas + "}")
                .andExpect(jsonPath("$.marked").value(1));
        TestNotifications.readAll(mvc, lan, "{\"upToId\": " + khoas + "}")
                .andExpect(jsonPath("$.marked").value(0));

        assertThat(TestNotifications.readAtOf(jdbc, mine)).isNotNull();
        assertThat(TestNotifications.readAtOf(jdbc, khoas)).isNull();
    }

    @Test
    void BR_NT_5_readAll_missingOrNotPositiveUpToId_400OnTheField() throws Exception {
        for (String body : List.of("{}", "{\"upToId\": 0}", "{\"upToId\": -3}")) {
            TestNotifications.readAll(mvc, lan, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fields.upToId").value(UP_TO_ID_INVALID));
        }
    }

    // ---------------------------------------------------------------- no couple needed, kept after the source

    @Test
    void BR_NT_3_withoutACouple_aPairRequestArrivesAndIsRead() throws Exception {
        Browser khoa = TestPairing.register(mvc, "khoa@mail.com", "Khoa");
        TestPairing.sendTo(mvc, khoa, lan);

        MvcResult list = TestNotifications.list(mvc, lan)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].type").value("PAIR_REQUEST_RECEIVED"))
                .andExpect(jsonPath("$.items[0].content").value("Khoa gửi bạn lời mời ghép đôi."))
                .andReturn();
        Number id = JsonPath.read(list.getResponse().getContentAsString(), "$.items[0].id");
        TestNotifications.unreadCount(mvc, lan).andExpect(jsonPath("$.count").value(1));

        TestNotifications.markRead(mvc, lan, id.longValue()).andExpect(status().isNoContent());

        TestNotifications.unreadCount(mvc, lan).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void BR_NT_4_staysAfterItsSourceIsDeleted() throws Exception {
        Pair couple = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long secret = TestSecrets.sealedId(mvc, couple.a(), "Chuyện hôm mưa", "…", 10);
        TestSecrets.setPrice(mvc, couple.a(), secret, 7).andExpect(status().isOk());

        TestSecrets.delete(mvc, couple.a(), secret).andExpect(status().isNoContent());

        TestNotifications.list(mvc, couple.b())
                .andExpect(jsonPath("$.items[0].type").value("SECRET_PRICE_CHANGED"))
                .andExpect(jsonPath("$.items[0].content").value("An vừa đổi giá Bí mật “Chuyện hôm mưa” thành 7 sao."));
    }

    @Test
    void notificationEndpoints_needLogin() throws Exception {
        mvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
    }

    /** A second person, without a session the test needs; returns their id. */
    private long registerKhoa() throws Exception {
        TestPairing.register(mvc, "khoa@mail.com", "Khoa");
        return TestPairing.userId(jdbc, "khoa@mail.com");
    }
}
