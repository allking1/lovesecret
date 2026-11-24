package com.project.lovesecret.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.auth.AuthProperties;
import com.project.lovesecret.auth.PairCodeProperties;
import com.project.lovesecret.breakup.BreakupProperties;
import com.project.lovesecret.common.validation.TextLimit;
import com.project.lovesecret.diary.DiaryProperties;
import com.project.lovesecret.event.EventProperties;
import com.project.lovesecret.notification.NotificationProperties;
import com.project.lovesecret.pairing.PairProperties;
import com.project.lovesecret.star.StarProperties;
import com.project.lovesecret.status.StatusProperties;
import com.project.lovesecret.support.IntegrationTest;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

/** application.yml binds exactly the values in SPEC §6. */
@IntegrationTest
class ConfigPropertiesTest {

    @Autowired
    AppProperties app;

    @Autowired
    AuthProperties auth;

    @Autowired
    PairProperties pair;

    @Autowired
    PairCodeProperties pairCode;

    @Autowired
    StarProperties star;

    @Autowired
    DiaryProperties diary;

    @Autowired
    StatusProperties status;

    @Autowired
    EventProperties event;

    @Autowired
    BreakupProperties breakup;

    @Autowired
    NotificationProperties notification;

    @Autowired
    LimitsProperties limits;

    @Autowired
    Environment environment;

    @Test
    void businessValuesMatchSpecSection6() {
        assertThat(app.timezone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));

        assertThat(auth.maxFailedLogins()).isEqualTo(5);
        assertThat(auth.lockoutDuration()).isEqualTo(Duration.ofMinutes(15));
        assertThat(auth.rememberMe().duration()).isEqualTo(Duration.ofDays(30));
        assertThat(auth.rememberMe().rotationGrace()).isEqualTo(Duration.ofMinutes(1));

        assertThat(pairCode.codeChangeDailyLimit()).isEqualTo(5);
        assertThat(pair.request().ttl()).isEqualTo(Duration.ofHours(72));
        assertThat(pair.request().dailyLimit()).isEqualTo(10);
        assertThat(pair.request().resendCooldown()).isEqualTo(Duration.ofHours(24));
        assertThat(pair.request().expiryCheckInterval()).isEqualTo(Duration.ofMinutes(10));

        assertThat(star.dailyLimit()).isEqualTo(10);
        assertThat(diary.editWindow()).isEqualTo(Duration.ofMinutes(5));
        assertThat(status.maxLength()).isEqualTo(60);
        assertThat(status.ttl()).isEqualTo(Duration.ofHours(24));

        assertThat(event.reminderDaysBefore()).containsExactly(3, 1);
        assertThat(event.reminderTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(event.dayMilestoneStep()).isEqualTo(100);

        assertThat(breakup.pauseDuration()).isEqualTo(Duration.ofHours(72));
        assertThat(notification.pollInterval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void limitsMatchSpecSection6() {
        assertThat(limits.email()).isEqualTo(254);
        assertThat(limits.password().min()).isEqualTo(8);
        assertThat(limits.password().max()).isEqualTo(64);
        assertThat(limits.displayName()).isEqualTo(50);
        assertThat(limits.eventName()).isEqualTo(100);
        assertThat(limits.eventsPerUser()).isEqualTo(100);
        assertThat(limits.diaryContent()).isEqualTo(5000);
        assertThat(limits.starMessage()).isEqualTo(200);
        assertThat(limits.secretTitle()).isEqualTo(100);
        assertThat(limits.secretContent()).isEqualTo(10000);
        assertThat(limits.secretMaxPrice()).isEqualTo(1000);
        assertThat(limits.pageSize()).isEqualTo(20);
    }

    /** Every {@link TextLimit} points at a real, positive configuration value. */
    @ParameterizedTest
    @EnumSource(TextLimit.class)
    void everyTextLimitKeyResolves(TextLimit limit) {
        Integer max = environment.getProperty(limit.propertyKey(), Integer.class);
        assertThat(max).as(limit.propertyKey()).isNotNull().isPositive();
    }
}
