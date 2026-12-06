package com.project.lovesecret.secret.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** SPEC 4.4: the transitions of a Secret and the states each one starts from, without Spring. */
class SecretTest {

    private static final long COUPLE = 7;
    private static final long AUTHOR = 1;
    private static final long PARTNER = 2;
    private static final Instant T0 = Instant.parse("2026-11-17T02:00:00Z");
    private static final Instant T1 = T0.plusSeconds(60);
    private static final Instant T2 = T0.plusSeconds(120);

    @Test
    void BR_SC_1_newSecret_isPrivate_seenOnlyByItsAuthor() {
        Secret secret = Secret.write(COUPLE, AUTHOR, null, "Nội dung", T0);

        assertThat(secret.getStatus()).isEqualTo(SecretStatus.PRIVATE);
        assertThat(secret.getPrice()).isNull();
        assertThat(secret.getSealedAt()).isNull();
        assertThat(secret.getCreatedAt()).isEqualTo(T0);
        assertThat(secret.isVisibleTo(AUTHOR)).isTrue();
        assertThat(secret.isVisibleTo(PARTNER)).isFalse();
    }

    @Test
    void BR_SC_2_seal_setsPriceAndSealedAt_visibleToPartner() {
        Secret secret = Secret.write(COUPLE, AUTHOR, "Tiêu đề", "Nội dung", T0);

        secret.seal(5, T1);

        assertThat(secret.getStatus()).isEqualTo(SecretStatus.SEALED);
        assertThat(secret.getPrice()).isEqualTo(5);
        assertThat(secret.getSealedAt()).isEqualTo(T1);
        assertThat(secret.getUpdatedAt()).isEqualTo(T1);
        assertThat(secret.isVisibleTo(PARTNER)).isTrue();
    }

    @Test
    void BR_SC_4_changePrice_keepsSealedAt() {
        Secret secret = sealed(5);

        secret.changePrice(9, T2);

        assertThat(secret.getPrice()).isEqualTo(9);
        assertThat(secret.getSealedAt()).isEqualTo(T1);
        assertThat(secret.getUpdatedAt()).isEqualTo(T2);
    }

    @Test
    void BR_SC_5_withdraw_clearsPriceAndSealedAt_hiddenAgain() {
        Secret secret = sealed(5);

        secret.withdraw(T2);

        assertThat(secret.getStatus()).isEqualTo(SecretStatus.PRIVATE);
        assertThat(secret.getPrice()).isNull();
        assertThat(secret.getSealedAt()).isNull();
        assertThat(secret.isVisibleTo(PARTNER)).isFalse();
    }

    @Test
    void BR_SC_7_open_keepsPricePaid_recordsMoment() {
        Secret secret = sealed(5);

        secret.open(T2);

        assertThat(secret.getStatus()).isEqualTo(SecretStatus.OPENED);
        assertThat(secret.isOpened()).isTrue();
        assertThat(secret.getPrice()).isEqualTo(5);
        assertThat(secret.getOpenedAt()).isEqualTo(T2);
    }

    @Test
    void BR_SC_3_rewrite_whilePrivateOrSealed_keepsPrice() {
        Secret secret = sealed(5);

        secret.rewrite(null, "Nội dung mới", T2);

        assertThat(secret.getTitle()).isNull();
        assertThat(secret.getContent()).isEqualTo("Nội dung mới");
        assertThat(secret.getPrice()).isEqualTo(5);
        assertThat(secret.getStatus()).isEqualTo(SecretStatus.SEALED);
    }

    @Test
    void BR_SC_10_openedSecret_refusesEveryChange() {
        Secret secret = sealed(5);
        secret.open(T2);

        assertThatThrownBy(() -> secret.rewrite(null, "Khác", T2)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> secret.changePrice(3, T2)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> secret.withdraw(T2)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> secret.seal(3, T2)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> secret.open(T2)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void transitionsFromTheWrongState_refused() {
        Secret privateOne = Secret.write(COUPLE, AUTHOR, null, "Nội dung", T0);
        assertThatThrownBy(() -> privateOne.changePrice(3, T1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> privateOne.withdraw(T1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> privateOne.open(T1)).isInstanceOf(IllegalStateException.class);

        Secret sealedOne = sealed(5);
        assertThatThrownBy(() -> sealedOne.seal(3, T2)).isInstanceOf(IllegalStateException.class);
    }

    private static Secret sealed(int price) {
        Secret secret = Secret.write(COUPLE, AUTHOR, "Tiêu đề", "Nội dung", T0);
        secret.seal(price, T1);
        return secret;
    }
}
