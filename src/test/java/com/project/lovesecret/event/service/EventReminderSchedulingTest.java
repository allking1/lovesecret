package com.project.lovesecret.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.project.lovesecret.common.config.AppProperties;
import com.project.lovesecret.common.time.SchedulingConfig;
import com.project.lovesecret.event.EventProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.SimpleTriggerContext;

/**
 * Integration tests switch scheduling off, so this checks the real registration: the reminder job runs every day
 * at {@code event.reminder-time} in {@code app.timezone} (BR-EV-9, SPEC §6), and the switch turns it off.
 */
class EventReminderSchedulingTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({EventProperties.class, AppProperties.class})
    static class JobConfig {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.class, JobConfig.class, EventReminderScheduling.class)
            .withBean(EventReminderJob.class, () -> mock(EventReminderJob.class))
            .withPropertyValues(
                    "app.timezone=Asia/Ho_Chi_Minh",
                    "app.public-url=http://localhost:8080",
                    "event.reminder-days-before=3,1",
                    "event.reminder-time=08:00",
                    "event.day-milestone-step=100");

    @Test
    void BR_EV_9_reminderJobRunsDailyAtReminderTimeInHoChiMinhCity() {
        runner.run(context -> {
            var tasks = context.getBean(ScheduledTaskHolder.class).getScheduledTasks();
            assertThat(tasks).hasSize(1);
            ScheduledTask task = tasks.iterator().next();
            assertThat(task.getTask()).isInstanceOfSatisfying(CronTask.class, cron -> {
                assertThat(cron.getExpression()).isEqualTo("0 0 8 * * *");
                // From 17/11/2026 09:00 in HCM (02:00 UTC), the next run is 18/11 08:00 in HCM = 01:00 UTC.
                Clock at = Clock.fixed(Instant.parse("2026-11-17T02:00:00Z"), ZoneOffset.UTC);
                assertThat(cron.getTrigger().nextExecution(new SimpleTriggerContext(at)))
                        .isEqualTo(Instant.parse("2026-11-18T01:00:00Z"));
            });
        });
    }

    @Test
    void schedulingSwitchedOff_registersNothing() {
        runner.withPropertyValues("app.scheduling.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(ScheduledTaskHolder.class));
    }
}
