package com.project.lovesecret.common.mail;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * E-mail infrastructure (SPEC §7.4): the {@link EmailSender} chosen by {@code app.mail.delivery}, and the executor
 * that sends off the business threads ({@code @Async(MailConfig.EXECUTOR)}).
 *
 * <p>Why a small dedicated pool rather than the application executor (virtual threads, unbounded): at 08:00 the
 * reminder job may produce a hundred e-mails at once, and a hundred SMTP connections from one Gmail account get
 * refused. Two threads send them one after the other; the queue absorbs the burst without slowing the job down. A
 * full queue drops the e-mail with a warning instead of throwing into the committing thread: the reminder is already
 * committed and shown in the web app. On shutdown the pool finishes what it is sending, up to {@link #SHUTDOWN_WAIT}
 * (the virtual-thread executor does not wait at all).
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
public class MailConfig {

    /** Bean name of the e-mail executor, for {@code @Async(MailConfig.EXECUTOR)}. */
    public static final String EXECUTOR = "mailExecutor";

    /** Longest wait for e-mails being sent at shutdown: one connection timeout plus one write timeout. */
    static final Duration SHUTDOWN_WAIT = Duration.ofSeconds(15);

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean(name = EXECUTOR)
    ThreadPoolTaskExecutor mailExecutor(MailDeliveryProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("mail-");
        executor.setCorePoolSize(properties.maxConcurrentSends());
        executor.setMaxPoolSize(properties.maxConcurrentSends());
        executor.setQueueCapacity(properties.queueCapacity());
        executor.setRejectedExecutionHandler((task, pool) -> log.warn(
                "E-mail dropped: {} e-mails already waiting", pool.getQueue().size()));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationMillis(SHUTDOWN_WAIT.toMillis());
        executor.setDaemon(true); // past SHUTDOWN_WAIT, a stuck Gmail connection must not keep the JVM alive
        return executor;
    }

    @Bean
    @ConditionalOnProperty(name = "app.mail.delivery", havingValue = "smtp")
    EmailSender smtpEmailSender(JavaMailSender mailSender, MailDeliveryProperties properties) {
        if (properties.fromAddress() == null || properties.fromAddress().isBlank()) {
            // Fail at startup rather than at 08:00 with every reminder e-mail.
            throw new IllegalStateException(
                    "app.mail.delivery=smtp needs MAIL_USERNAME and MAIL_PASSWORD (or set MAIL_DELIVERY=log)");
        }
        return new SmtpEmailSender(mailSender, properties.fromAddress(), properties.fromName());
    }

    @Bean
    @ConditionalOnProperty(name = "app.mail.delivery", havingValue = "log")
    EmailSender loggingEmailSender() {
        return new LoggingEmailSender();
    }
}
