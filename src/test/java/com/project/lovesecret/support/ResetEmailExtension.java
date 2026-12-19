package com.project.lovesecret.support;

import static org.awaitility.Awaitility.await;

import com.project.lovesecret.common.mail.MailConfig;
import java.time.Duration;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Before every integration test: waits until the e-mails of the previous test have left the mail executor, then
 * empties the {@link RecordingEmailSender}. Without the wait, a late e-mail of the previous test (sent
 * asynchronously after its commit) could land in this test's recording.
 */
public class ResetEmailExtension implements BeforeEachCallback {

    private static final Duration WAIT = Duration.ofSeconds(10);

    @Override
    public void beforeEach(ExtensionContext context) {
        ApplicationContext spring = SpringExtension.getApplicationContext(context);
        ThreadPoolTaskExecutor mail = spring.getBean(MailConfig.EXECUTOR, ThreadPoolTaskExecutor.class);
        await().atMost(WAIT)
                .until(() -> mail.getThreadPoolExecutor().getCompletedTaskCount()
                        == mail.getThreadPoolExecutor().getTaskCount());
        spring.getBean(RecordingEmailSender.class).reset();
    }
}
