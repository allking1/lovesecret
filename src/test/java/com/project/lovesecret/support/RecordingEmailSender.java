package com.project.lovesecret.support;

import static org.awaitility.Awaitility.await;

import com.project.lovesecret.common.mail.EmailDeliveryException;
import com.project.lovesecret.common.mail.EmailMessage;
import com.project.lovesecret.common.mail.EmailSender;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The {@link EmailSender} of every integration test ({@link EmailTestConfiguration}): keeps what would have been
 * sent. E-mails are sent asynchronously after commit, so tests wait for them with {@link #awaitSent(int)} rather
 * than reading {@link #sent()} right away.
 */
public class RecordingEmailSender implements EmailSender {

    private static final Duration WAIT = Duration.ofSeconds(10);

    /** One call of {@link #send}: the message and the thread that sent it. */
    public record Attempt(EmailMessage message, String threadName) {}

    private final List<Attempt> attempts = new CopyOnWriteArrayList<>();
    private volatile boolean failing;
    private volatile Consumer<EmailMessage> onSend = message -> {};

    @Override
    public void send(EmailMessage message) {
        attempts.add(new Attempt(message, Thread.currentThread().getName()));
        onSend.accept(message);
        if (failing) {
            throw new EmailDeliveryException("simulated SMTP failure", new IllegalStateException("535 bad login"));
        }
    }

    /** From now on every send fails, like Gmail refusing the login. */
    public void failEverySend() {
        failing = true;
    }

    /** Runs {@code check} inside every send, on the sending thread, before it succeeds or fails. */
    public void onSend(Consumer<EmailMessage> check) {
        onSend = check;
    }

    /** Waits until {@code count} sends were attempted (successful or not), and returns them. */
    public List<Attempt> awaitAttempts(int count) {
        await().atMost(WAIT).until(() -> attempts.size() >= count);
        return List.copyOf(attempts);
    }

    /** Waits until {@code count} messages were sent, and returns them. */
    public List<EmailMessage> awaitSent(int count) {
        return awaitAttempts(count).stream().map(Attempt::message).toList();
    }

    /** What was attempted so far, without waiting. */
    public List<EmailMessage> sent() {
        return attempts.stream().map(Attempt::message).toList();
    }

    void reset() {
        attempts.clear();
        failing = false;
        onSend = message -> {};
    }
}
