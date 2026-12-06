package com.project.lovesecret.secret.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The Secret sentences that carry names, titles and numbers (BR-SC-4, -6, -8, -9, -10, BR-SC-14). */
class SecretTextsTest {

    @Test
    void BR_SC_4_priceChanged_withAndWithoutTitle() {
        assertThat(SecretTexts.priceChanged("An", "Chuyện hôm qua", 7))
                .isEqualTo("An vừa đổi giá Bí mật “Chuyện hôm qua” thành 7 sao.");
        assertThat(SecretTexts.priceChanged("An", null, 7)).isEqualTo("An vừa đổi giá một Bí mật thành 7 sao.");
    }

    @Test
    void BR_SC_9_opened_withAndWithoutTitle() {
        assertThat(SecretTexts.opened("Bình", "Chuyện hôm qua"))
                .isEqualTo("Bình vừa mở Bí mật “Chuyện hôm qua” của bạn.");
        assertThat(SecretTexts.opened("Bình", null)).isEqualTo("Bình vừa mở một Bí mật của bạn.");
    }

    @Test
    void BR_SC_8_priceChangedRefusal_namesTheNewPrice() {
        assertThat(SecretTexts.priceChangedRefusal(12)).isEqualTo("Giá vừa đổi thành 12 sao. Xem lại rồi mở nhé.");
    }

    @Test
    void BR_SC_6_notEnoughStars_saysWhatIsMissing() {
        assertThat(SecretTexts.notEnoughStars(3, 10)).isEqualTo("Bạn có 3 sao, cần thêm 7 sao nữa để mở Bí mật này.");
        assertThat(SecretTexts.notEnoughStars(0, 1)).isEqualTo("Bạn có 0 sao, cần thêm 1 sao nữa để mở Bí mật này.");
    }

    @Test
    void BR_SC_10_alreadyOpened_namesTheAction() {
        assertThat(SecretTexts.alreadyOpened("đổi giá")).isEqualTo("Bí mật này đã được mở nên không đổi giá được nữa.");
    }
}
