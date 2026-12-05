package com.project.lovesecret.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestEvents;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SPEC 5.2 Events through the API: CRUD, privacy (BR-EV-1), validation (BR-EV-2, BR-EV-8), "today" in
 * Asia/Ho_Chi_Minh (BR-EV-6), the computed view and list order (BR-EV-10), and the couple rules (SPEC 5, BR-BR-2).
 * The clock starts at 17/11/2026 09:00 in Ho Chi Minh City.
 */
@IntegrationTest
class EventApiTest {

    private static final String TODAY = "2026-11-17";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    Pair pair;
    long an;

    @BeforeEach
    void pairUp() throws Exception {
        pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = TestPairing.userId(jdbc, "an@mail.com");
    }

    // --- BR-EV-2, BR-EV-10: create, read, change, delete ---

    @Test
    void BR_EV_2_create_returnsEventWithComputedCounts() throws Exception {
        String body = TestEvents.create(mvc, pair.a(), "  Ngày yêu nhau  ", "2026-01-01", "DAY")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.matchesPattern("/api/events/\\d+")))
                .andExpect(jsonPath("$.name").value("Ngày yêu nhau"))
                .andExpect(jsonPath("$.originDate").value("2026-01-01"))
                .andExpect(jsonPath("$.countType").value("DAY"))
                // 17/11/2026 is day 321 (BR-EV-3); the next milestone is day 400 = 04/02/2027.
                .andExpect(jsonPath("$.elapsed.value").value(321))
                .andExpect(jsonPath("$.elapsed.unit").value("DAY"))
                .andExpect(jsonPath("$.nextMilestone.date").value("2027-02-04"))
                .andExpect(jsonPath("$.nextMilestone.ordinal").value(400))
                .andExpect(jsonPath("$.nextMilestone.daysUntil").value(79))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Map<String, Object> event = JsonPath.read(body, "$");
        assertThat(event).containsOnlyKeys("id", "name", "originDate", "countType", "elapsed", "nextMilestone");
        assertThat(jdbc.queryForObject("SELECT owner_id FROM event", Long.class))
                .isEqualTo(an);
    }

    @Test
    void BR_EV_10_birthday_daysSinceLastBirthdayAndNextBirthday() throws Exception {
        TestEvents.create(mvc, pair.a(), "Sinh nhật em", "2000-02-14", "BIRTHDAY")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.elapsed.value").value(276))
                .andExpect(jsonPath("$.elapsed.unit").value("DAY"))
                .andExpect(jsonPath("$.nextMilestone.date").value("2027-02-14"))
                .andExpect(jsonPath("$.nextMilestone.ordinal").value(27))
                .andExpect(jsonPath("$.nextMilestone.daysUntil").value(89));
    }

    @Test
    void BR_EV_8_milestoneToday_daysUntilZero() throws Exception {
        TestEvents.create(mvc, pair.a(), "Tròn tháng", "2026-10-17", "MONTH")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.elapsed.value").value(1))
                .andExpect(jsonPath("$.elapsed.unit").value("MONTH"))
                .andExpect(jsonPath("$.nextMilestone.date").value(TODAY))
                .andExpect(jsonPath("$.nextMilestone.daysUntil").value(0));
    }

    @Test
    void BR_EV_2_getUpdateDelete() throws Exception {
        long id = TestEvents.createId(mvc, pair.a(), "Ngày yêu nhau", "2026-01-01", "DAY");

        TestEvents.get(mvc, pair.a(), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        TestEvents.update(mvc, pair.a(), id, "{\"name\": \"Ngày mình yêu nhau\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ngày mình yêu nhau"))
                .andExpect(jsonPath("$.countType").value("DAY"))
                .andExpect(jsonPath("$.originDate").value("2026-01-01"));
        TestEvents.update(mvc, pair.a(), id, "{\"originDate\": \"2025-11-17\", \"countType\": \"YEAR\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ngày mình yêu nhau"))
                .andExpect(jsonPath("$.elapsed.value").value(1))
                .andExpect(jsonPath("$.elapsed.unit").value("YEAR"))
                .andExpect(jsonPath("$.nextMilestone.date").value(TODAY));
        TestEvents.update(mvc, pair.a(), id, "{\"countType\": \"MONTH\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originDate").value("2025-11-17"))
                .andExpect(jsonPath("$.elapsed.value").value(12))
                .andExpect(jsonPath("$.elapsed.unit").value("MONTH"));

        TestEvents.delete(mvc, pair.a(), id).andExpect(status().isNoContent());

        TestEvents.get(mvc, pair.a(), id).andExpect(status().isNotFound());
        assertThat(TestEvents.eventCount(jdbc)).isZero();
    }

    @Test
    void BR_EV_2_emptyPatch_changesNothing() throws Exception {
        long id = TestEvents.createId(mvc, pair.a(), "Ngày yêu nhau", "2026-01-01", "DAY");

        TestEvents.update(mvc, pair.a(), id, "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ngày yêu nhau"))
                .andExpect(jsonPath("$.countType").value("DAY"));
    }

    // --- BR-EV-1: only the owner sees an event ---

    @Test
    void BR_EV_1_partnerCannotSeeOrChange_sameAnswerAsMissing() throws Exception {
        long id = TestEvents.createId(mvc, pair.a(), "Bất ngờ", "2026-01-01", "DAY");
        long missing = id + 1000;

        String hidden = TestEvents.get(mvc, pair.b(), id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String absent =
                TestEvents.get(mvc, pair.b(), missing).andReturn().getResponse().getContentAsString();
        assertThat(hidden).isEqualTo(absent);
        TestEvents.update(mvc, pair.b(), id, "{\"name\": \"Đổi\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        TestEvents.delete(mvc, pair.b(), id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        TestEvents.list(mvc, pair.b())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        TestEvents.get(mvc, pair.a(), id).andExpect(jsonPath("$.name").value("Bất ngờ"));
        TestEvents.list(mvc, pair.a()).andExpect(jsonPath("$.items.length()").value(1));
    }

    // --- BR-EV-2: validation ---

    @Test
    void BR_EV_2_name_blankOrTooLongRejected_hundredCharsAccepted() throws Exception {
        TestEvents.create(mvc, pair.a(), "  ", TODAY, "DAY")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").value("Không được để trống."));
        TestEvents.create(mvc, pair.a(), "😀".repeat(101), TODAY, "DAY")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").value("Tối đa 100 ký tự."));
        TestEvents.create(mvc, pair.a(), "😀".repeat(100), TODAY, "DAY").andExpect(status().isCreated());

        long id = TestEvents.createId(mvc, pair.a(), "Tên", TODAY, "DAY");
        TestEvents.update(mvc, pair.a(), id, "{\"name\": \" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").value("Không được để trống."));
    }

    @Test
    void BR_EV_2_countType_missingOrUnknownRejectedOnItsField() throws Exception {
        TestEvents.createRaw(mvc, pair.a(), "{\"name\": \"Tên\", \"originDate\": \"" + TODAY + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(
                        jsonPath("$.fields.countType").value("Chọn cách đếm: theo ngày, tháng, năm hoặc sinh nhật."));
        TestEvents.create(mvc, pair.a(), "Tên", TODAY, "WEEK")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.countType")
                        .value("Giá trị này không được nhận. Chọn một trong: DAY, MONTH, YEAR, BIRTHDAY."));
        assertThat(TestEvents.eventCount(jdbc)).isZero();
    }

    @Test
    void BR_EV_2_originDate_missingOrNotARealDateRejectedOnItsField() throws Exception {
        TestEvents.createRaw(mvc, pair.a(), "{\"name\": \"Tên\", \"countType\": \"DAY\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.originDate").value("Chọn ngày gốc của sự kiện."));
        TestEvents.create(mvc, pair.a(), "Tên", "2026-02-30", "DAY")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.originDate")
                        .value("Ngày phải có dạng năm-tháng-ngày (yyyy-MM-dd) và là ngày có thật, ví dụ 2026-02-14."));
        assertThat(TestEvents.eventCount(jdbc)).isZero();
    }

    // --- BR-EV-8: origin from 01/01/1900 to today; at most 100 events per person ---

    @Test
    void BR_EV_8_origin_todayAccepted_tomorrowRejected() throws Exception {
        TestEvents.create(mvc, pair.a(), "Hôm nay", TODAY, "DAY")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.elapsed.value").value(1));

        TestEvents.create(mvc, pair.a(), "Ngày mai", "2026-11-18", "DAY")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.originDate")
                        .value("Ngày này chưa tới. Sự kiện đếm từ một ngày đã qua, chọn hôm nay hoặc một ngày"
                                + " trước đó."));
        assertThat(TestEvents.eventCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_EV_8_origin_1900Accepted_1899Rejected() throws Exception {
        TestEvents.create(mvc, pair.a(), "Xưa", "1900-01-01", "YEAR")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.elapsed.value").value(126));

        TestEvents.create(mvc, pair.a(), "Xưa hơn", "1899-12-31", "YEAR")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.originDate").value("Chọn ngày từ 01/01/1900 trở đi."));
    }

    @Test
    void BR_EV_8_patchToFutureOriginRejected() throws Exception {
        long id = TestEvents.createId(mvc, pair.a(), "Tên", TODAY, "DAY");

        TestEvents.update(mvc, pair.a(), id, "{\"originDate\": \"2026-11-18\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.originDate").exists());
        TestEvents.get(mvc, pair.a(), id).andExpect(jsonPath("$.originDate").value(TODAY));
    }

    @Test
    void BR_EV_8_hundredthEventAccepted_hundredAndFirstRejected() throws Exception {
        for (int i = 0; i < 99; i++) {
            TestEvents.insertEvent(
                    jdbc, pair.coupleId(), an, "Sự kiện " + i, LocalDate.parse(TODAY), "DAY", clock.instant());
        }
        TestEvents.create(mvc, pair.a(), "Thứ 100", TODAY, "DAY").andExpect(status().isCreated());

        TestEvents.create(mvc, pair.a(), "Thứ 101", TODAY, "DAY")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_LIMIT_REACHED"))
                .andExpect(jsonPath("$.message")
                        .value("Bạn đã có 100 sự kiện, mức tối đa. Xóa bớt một sự kiện để thêm sự kiện mới."));
        assertThat(TestEvents.eventCount(jdbc)).isEqualTo(100);
        // The limit is per person: the partner still has room.
        TestEvents.create(mvc, pair.b(), "Của Bình", TODAY, "DAY").andExpect(status().isCreated());
    }

    // --- BR-EV-6: "today" is the Ho Chi Minh City date ---

    @Test
    void BR_EV_6_todayIsHoChiMinhDate_notUtcDate() throws Exception {
        // 23:30 UTC on 17/11 is 06:30 on 18/11 in Ho Chi Minh City.
        clock.setInstant(Instant.parse("2026-11-17T23:30:00Z"));

        TestEvents.create(mvc, pair.a(), "Sáng nay", "2026-11-18", "DAY")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.elapsed.value").value(1));
        TestEvents.create(mvc, pair.a(), "Hôm qua", "2026-11-17", "DAY")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.elapsed.value").value(2));
    }

    // --- BR-EV-10: nearest milestone first, cursor-paged ---

    @Test
    void BR_EV_10_listsNearestMilestoneFirst() throws Exception {
        long day = TestEvents.createId(mvc, pair.a(), "Yêu nhau", "2026-01-01", "DAY"); // 04/02/2027
        long birthday = TestEvents.createId(mvc, pair.a(), "Sinh nhật", "2000-11-20", "BIRTHDAY"); // 20/11/2026
        long month = TestEvents.createId(mvc, pair.a(), "Tháng", "2026-10-17", "MONTH"); // today

        String body = TestEvents.list(mvc, pair.a())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasMore").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Number> ids = JsonPath.read(body, "$.items[*].id");
        assertThat(ids.stream().map(Number::longValue)).containsExactly(month, birthday, day);
    }

    @Test
    void BR_EV_10_cursorPaging_twentyThenFive_sortedByMilestoneThenId() throws Exception {
        LocalDate today = LocalDate.parse(TODAY);
        for (int i = 0; i < 25; i++) {
            // Origins 0..12 days ago, so several events share a milestone date and the id breaks the tie.
            TestEvents.insertEvent(
                    jdbc, pair.coupleId(), an, "Sự kiện " + i, today.minusDays(i % 13), "DAY", clock.instant());
        }

        String first = TestEvents.list(mvc, pair.a())
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");
        String second = TestEvents.list(mvc, pair.a(), cursor)
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Map<String, Object>> all = new ArrayList<>(JsonPath.read(first, "$.items"));
        all.addAll(JsonPath.read(second, "$.items"));
        assertThat(all).hasSize(25);
        assertThat(all.stream().map(e -> e.get("id")).distinct()).hasSize(25);
        Comparator<Map<String, Object>> byMilestoneThenId = Comparator.comparing(
                        (Map<String, Object> e) -> (String) JsonPath.read(e, "$.nextMilestone.date"))
                .thenComparingLong(e -> ((Number) e.get("id")).longValue());
        assertThat(all).isSortedAccordingTo(byMilestoneThenId);
    }

    @Test
    void BR_EV_10_malformedCursorRejectedOnItsField() throws Exception {
        TestEvents.list(mvc, pair.a(), "not-a-cursor")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.cursor").exists());
    }

    // --- SPEC 5, BR-BR-2: couple rules ---

    @Test
    void BR_BR_2_paused_readAllowed_writesRefused() throws Exception {
        long id = TestEvents.createId(mvc, pair.a(), "Ngày yêu nhau", "2026-01-01", "DAY");
        TestPairing.pause(jdbc, pair.coupleId(), an, clock.instant());

        TestEvents.list(mvc, pair.a())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
        TestEvents.get(mvc, pair.a(), id).andExpect(status().isOk());
        TestEvents.create(mvc, pair.a(), "Mới", TODAY, "DAY")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        TestEvents.update(mvc, pair.a(), id, "{\"name\": \"Đổi\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        TestEvents.delete(mvc, pair.a(), id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        assertThat(jdbc.queryForObject("SELECT name FROM event", String.class)).isEqualTo("Ngày yêu nhau");
    }

    @Test
    void notInCouple_readAndWriteRefused() throws Exception {
        Browser single = TestPairing.register(mvc, "chi@mail.com", "Chi");

        TestEvents.list(mvc, single)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestEvents.create(mvc, single, "Tên", TODAY, "DAY")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
    }
}
