package com.project.lovesecret.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the application's {@code EmailSender} with a {@link RecordingEmailSender}: tests never send e-mail. */
@TestConfiguration(proxyBeanMethods = false)
public class EmailTestConfiguration {

    @Bean
    @Primary
    RecordingEmailSender recordingEmailSender() {
        return new RecordingEmailSender();
    }
}
