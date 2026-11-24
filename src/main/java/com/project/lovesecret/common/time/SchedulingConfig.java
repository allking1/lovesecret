package com.project.lovesecret.common.time;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} jobs (SPEC §7.3). Integration tests switch it off with
 * {@code app.scheduling.enabled=false}: they move the clock around and call jobs directly, and a job
 * firing in the background at a random moment would make them flaky.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {}
