package com.project.lovesecret.common.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.common.mail.MailDeliveryProperties.MailDelivery;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** The e-mail infrastructure of SPEC §7.4, without Spring. */
class MailConfigTest {

    private final MailConfig config = new MailConfig();

    @Test
    void smtpWithoutAccount_failsAtStartup() {
        MailDeliveryProperties noAccount = new MailDeliveryProperties(MailDelivery.SMTP, "", "LoveSecret", 2, 500);

        assertThatThrownBy(() -> config.smtpEmailSender(new JavaMailSenderImpl(), noAccount))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_USERNAME");
    }

    /** A full queue drops the e-mail instead of throwing into the thread that just committed the reminder. */
    @Test
    void fullQueue_dropsTheEmail_withoutThrowing() throws Exception {
        ThreadPoolTaskExecutor executor =
                config.mailExecutor(new MailDeliveryProperties(MailDelivery.LOG, "", "LoveSecret", 1, 1));
        executor.initialize();
        CountDownLatch release = new CountDownLatch(1);
        try {
            executor.execute(() -> await(release)); // the only thread
            executor.execute(() -> await(release)); // the only queue slot

            assertThatCode(() -> executor.execute(() -> {})).doesNotThrowAnyException();
            assertThat(executor.getThreadPoolExecutor().getQueue()).hasSize(1);
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }

    @Test
    void emailAddresses_areMaskedForLogs() {
        assertThat(EmailAddresses.mask("lan@gmail.com")).isEqualTo("l***@gmail.com");
        assertThat(EmailAddresses.mask("no-at-sign")).isEqualTo("***");
        assertThat(EmailAddresses.mask(null)).isEqualTo("***");
        assertThat(new EmailMessage("lan@gmail.com", "S", "t", "h").toString())
                .isEqualTo("EmailMessage[to=l***@gmail.com]");
    }

    @Test
    void subjectWithALineBreak_isRefused() {
        assertThatThrownBy(() -> new EmailMessage("lan@gmail.com", "a\nBcc: x@y.z", "t", "h"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
