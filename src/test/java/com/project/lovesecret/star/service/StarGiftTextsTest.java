package com.project.lovesecret.star.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The sentences of star gifting (BR-SG-2, BR-SG-6). */
class StarGiftTextsTest {

    @Test
    void BR_SG_6_notificationNamesGiverStarsAndMessage() {
        assertThat(StarGiftTexts.received("Khoa", 3, "Cảm ơn bữa tối"))
                .isEqualTo("Khoa vừa tặng bạn 3 sao: “Cảm ơn bữa tối”");
    }

    @Test
    void BR_SG_6_longestNotificationFitsTheColumn() {
        // display name and message at their configured maximum (50 and 200), plus the widest amount
        String content = StarGiftTexts.received("n".repeat(50), 10, "m".repeat(200));

        assertThat(content.length()).isLessThanOrEqualTo(500);
    }

    @Test
    void BR_SG_2_refusalsSayWhatIsLeft() {
        assertThat(StarGiftTexts.dailyLimitReached(10))
                .isEqualTo("Hôm nay bạn đã tặng đủ 10 sao rồi, mai tặng tiếp nhé.");
        assertThat(StarGiftTexts.onlyRemaining(3)).isEqualTo("Hôm nay bạn chỉ còn tặng được 3 sao thôi.");
    }
}
