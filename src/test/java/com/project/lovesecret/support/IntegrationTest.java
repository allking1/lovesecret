package com.project.lovesecret.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Full application on a real MySQL (Testcontainers) with a {@link MutableClock} and MockMvc.
 * Keep every integration test on exactly this annotation so they all share one cached Spring
 * context and one MySQL container; adding per-class configuration would start another one.
 * Before each test the clock is reset to {@link MutableClockConfiguration#DEFAULT_NOW}, every
 * table is emptied ({@link CleanDatabaseExtension}) and the recorded e-mails are cleared
 * ({@link ResetEmailExtension}); e-mails are never really sent ({@link RecordingEmailSender}).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
// Profile `test` keeps the developer's optional .env file out of the tests (application.yml).
@ActiveProfiles("test")
@SpringBootTest(
        properties = {
            "app.scheduling.enabled=false", // jobs are called directly, never by a timer
            "app.mail.delivery=log" // no SMTP credentials needed; RecordingEmailSender replaces the sender anyway
        })
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class, EmailTestConfiguration.class})
// E-mails of the previous test drain before its data is wiped (they read users).
@ExtendWith({ResetEmailExtension.class, ResetClockExtension.class, CleanDatabaseExtension.class})
public @interface IntegrationTest {}
