package com.project.lovesecret.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full application on a real MySQL (Testcontainers) with a {@link MutableClock} and MockMvc.
 * Keep every integration test on exactly this annotation so they all share one cached Spring
 * context and one MySQL container; adding per-class configuration would start another one.
 * Before each test the clock is reset to {@link MutableClockConfiguration#DEFAULT_NOW} and every
 * table is emptied ({@link CleanDatabaseExtension}).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = "app.scheduling.enabled=false") // jobs are called directly, never by a timer
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
@ExtendWith({ResetClockExtension.class, CleanDatabaseExtension.class})
public @interface IntegrationTest {}
