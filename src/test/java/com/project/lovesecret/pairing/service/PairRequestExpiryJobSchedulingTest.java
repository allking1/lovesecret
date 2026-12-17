package com.project.lovesecret.pairing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.project.lovesecret.common.time.SchedulingConfig;
import com.project.lovesecret.pairing.PairProperties;
import com.project.lovesecret.pairing.repository.PairRequestRepository;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Integration tests switch scheduling off, so this checks the real registration: the expiry job runs
 * every {@code pair.request.expiry-check-interval} (SPEC §6), and the switch really turns it off.
 */
class PairRequestExpiryJobSchedulingTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(PairProperties.class)
    static class JobConfig {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.class, JobConfig.class)
            .withBean(PairRequestRepository.class, () -> mock(PairRequestRepository.class))
            .withBean(TransactionTemplate.class, () -> mock(TransactionTemplate.class))
            .withBean(PairingNotifications.class, () -> mock(PairingNotifications.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(PairRequestExpiryJob.class)
            .withPropertyValues(
                    "pair.request.ttl=72h",
                    "pair.request.daily-limit=10",
                    "pair.request.resend-cooldown=24h",
                    "pair.request.expiry-check-interval=10m");

    @Test
    void BR_PR_8_expiryJobRunsEveryConfiguredInterval() {
        runner.run(context -> {
            var tasks = context.getBean(ScheduledTaskHolder.class).getScheduledTasks();
            assertThat(tasks).hasSize(1);
            ScheduledTask task = tasks.iterator().next();
            assertThat(task.getTask()).isInstanceOfSatisfying(FixedDelayTask.class, delay -> {
                assertThat(delay.getIntervalDuration()).isEqualTo(Duration.ofMinutes(10));
                assertThat(delay.getInitialDelayDuration()).isEqualTo(Duration.ofMinutes(10));
            });
        });
    }

    @Test
    void schedulingSwitchedOff_registersNothing() {
        runner.withPropertyValues("app.scheduling.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(ScheduledTaskHolder.class));
    }
}
