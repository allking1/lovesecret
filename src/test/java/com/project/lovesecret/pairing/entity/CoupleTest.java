package com.project.lovesecret.pairing.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Couple day counting and member order (no Spring). */
class CoupleTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    void create_storesTheSmallerIdFirst() {
        Couple couple = Couple.create(9, 4, Instant.parse("2026-11-17T02:00:00Z"));

        assertThat(couple.getUser1Id()).isEqualTo(4);
        assertThat(couple.getUser2Id()).isEqualTo(9);
        assertThat(couple.getStatus()).isEqualTo(CoupleStatus.ACTIVE);
        assertThat(couple.partnerOf(4)).isEqualTo(9);
        assertThat(couple.partnerOf(9)).isEqualTo(4);
    }

    @Test
    void create_needsTwoDifferentUsers() {
        assertThatThrownBy(() -> Couple.create(4, 4, Instant.EPOCH)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void partnerOf_strangerIsAnError() {
        Couple couple = Couple.create(1, 2, Instant.EPOCH);

        assertThat(couple.hasMember(3)).isFalse();
        assertThatThrownBy(() -> couple.partnerOf(3)).isInstanceOf(IllegalArgumentException.class);
    }

    /** 23:59:59 in Ho Chi Minh City is still the 17th there, although it is the 17th 16:59 UTC. */
    @Test
    void dayNumber_firstDayIsDayOne_countedInHoChiMinhTime() {
        Couple couple = Couple.create(1, 2, Instant.parse("2026-11-17T16:59:59Z"));

        assertThat(couple.startedOn(HCM)).isEqualTo(LocalDate.of(2026, 11, 17));
        assertThat(couple.dayNumber(LocalDate.of(2026, 11, 17), HCM)).isEqualTo(1);
        assertThat(couple.dayNumber(LocalDate.of(2026, 11, 18), HCM)).isEqualTo(2);
        assertThat(couple.dayNumber(LocalDate.of(2027, 2, 24), HCM)).isEqualTo(100);
    }

    @Test
    void dayNumber_justAfterMidnightInHoChiMinhTime_isTheNextDay() {
        Couple couple = Couple.create(1, 2, Instant.parse("2026-11-17T17:00:00Z")); // 18th 00:00 HCM

        assertThat(couple.startedOn(HCM)).isEqualTo(LocalDate.of(2026, 11, 18));
        assertThat(couple.dayNumber(LocalDate.of(2026, 11, 18), HCM)).isEqualTo(1);
    }
}
