package com.project.lovesecret.event.service;

import com.project.lovesecret.common.config.AppProperties;
import com.project.lovesecret.event.EventProperties;
import java.time.LocalTime;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronTrigger;

/**
 * Runs {@link EventReminderJob} every day at {@code event.reminder-time} in {@code app.timezone} (BR-EV-9, SPEC
 * §6). Built from the two settings instead of a cron string in {@code @Scheduled}, so the time stays one
 * {@code HH:mm} value in application.yml. Only takes effect while scheduling is on ({@code SchedulingConfig},
 * {@code app.scheduling.enabled}).
 */
@Configuration(proxyBeanMethods = false)
public class EventReminderScheduling implements SchedulingConfigurer {

    private final EventReminderJob job;
    private final EventProperties properties;
    private final AppProperties app;

    public EventReminderScheduling(EventReminderJob job, EventProperties properties, AppProperties app) {
        this.job = job;
        this.properties = properties;
        this.app = app;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addCronTask(
                new CronTask(job::remindDue, new CronTrigger(cron(properties.reminderTime()), app.timezone())));
    }

    /** Spring cron (second minute hour day month weekday) for every day at {@code time}. */
    static String cron(LocalTime time) {
        return time.getSecond() + " " + time.getMinute() + " " + time.getHour() + " * * *";
    }
}
