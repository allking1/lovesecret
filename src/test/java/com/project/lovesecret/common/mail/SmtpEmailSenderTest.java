package com.project.lovesecret.common.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * {@link SmtpEmailSender} against GreenMail, a real SMTP server running inside the test: login, the MIME structure
 * and Vietnamese in UTF-8, as Gmail would receive them (SPEC §7.4). No STARTTLS here; production requires it.
 */
class SmtpEmailSenderTest {

    private static final String ACCOUNT = "lovesecret.app@test.local";
    private static final String APP_PASSWORD = "abcdefghijklmnop";

    @RegisterExtension
    static final GreenMailExtension smtp = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
            .withConfiguration(GreenMailConfiguration.aConfig().withUser(ACCOUNT, ACCOUNT, APP_PASSWORD));

    private static final EmailMessage REMINDER = new EmailMessage(
            "lan@mail.com",
            "Ngày mai là “Yêu nhau” tròn 100 ngày",
            "Lan ơi,\n\nNgày mai là “Yêu nhau” tròn 100 ngày.",
            "<p>Lan ơi,</p><p>Ngày mai là “Yêu nhau” tròn 100 ngày.</p>");

    @Test
    void send_logsInAndDeliversAMultipartUtf8Message() throws Exception {
        new SmtpEmailSender(mailSender(APP_PASSWORD), ACCOUNT, "LoveSecret").send(REMINDER);

        MimeMessage[] received = smtp.getReceivedMessages();
        assertThat(received).hasSize(1);
        MimeMessage message = received[0];
        assertThat(message.getSubject()).isEqualTo("Ngày mai là “Yêu nhau” tròn 100 ngày");
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo(ACCOUNT);
        assertThat(from.getPersonal()).isEqualTo("LoveSecret");
        assertThat(message.getAllRecipients()).extracting(Object::toString).containsExactly("lan@mail.com");
        assertThat(message.getContentType()).startsWith("multipart/mixed");
        String body = GreenMailUtil.getBody(message);
        assertThat(body).contains("multipart/alternative", "text/plain; charset=UTF-8", "text/html;charset=UTF-8");
        assertThat(texts((Multipart) message.getContent()))
                .contains(REMINDER.text())
                .contains(REMINDER.html());
    }

    /** The handwritten header travels inside the message, so clients show it without loading anything (SPEC §7.4). */
    @Test
    void send_attachesInlineImages_underTheirContentId() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
        EmailMessage withHeader = new EmailMessage(
                REMINDER.to(),
                REMINDER.subject(),
                REMINDER.text(),
                "<img src=\"cid:lovesecret-header\">" + REMINDER.html(),
                List.of(new InlineImage("lovesecret-header", new ByteArrayResource(png), "image/png")));

        new SmtpEmailSender(mailSender(APP_PASSWORD), ACCOUNT, "LoveSecret").send(withHeader);

        MimeMessage message = smtp.getReceivedMessages()[0];
        List<BodyPart> images = new ArrayList<>();
        for (BodyPart part : parts((Multipart) message.getContent())) {
            if (part.getHeader("Content-ID") != null) {
                images.add(part);
            }
        }
        assertThat(images).hasSize(1);
        BodyPart image = images.getFirst();
        assertThat(image.getHeader("Content-ID")).containsExactly("<lovesecret-header>");
        assertThat(image.getContentType()).startsWith("image/png");
        assertThat(image.getDisposition()).isEqualTo(BodyPart.INLINE);
        assertThat(image.getInputStream().readAllBytes()).isEqualTo(png);
        assertThat(GreenMailUtil.getBody(message)).contains("multipart/related");
    }

    @Test
    void send_wrongAppPassword_throwsEmailDeliveryException() {
        SmtpEmailSender sender = new SmtpEmailSender(mailSender("wrong-password"), ACCOUNT, "LoveSecret");

        assertThatThrownBy(() -> sender.send(REMINDER)).isInstanceOf(EmailDeliveryException.class);
        assertThat(smtp.getReceivedMessages()).isEmpty();
    }

    private static JavaMailSenderImpl mailSender(String password) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(smtp.getSmtp().getPort());
        sender.setUsername(ACCOUNT);
        sender.setPassword(password);
        sender.setDefaultEncoding("UTF-8");
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.auth", "true");
        sender.setJavaMailProperties(properties);
        return sender;
    }

    /** Every leaf part, however deeply the multiparts are nested. */
    private static List<BodyPart> parts(Multipart multipart) throws Exception {
        List<BodyPart> leaves = new ArrayList<>();
        for (int i = 0; i < multipart.getCount(); i++) {
            BodyPart part = multipart.getBodyPart(i);
            if (part.getContent() instanceof Multipart nested) {
                leaves.addAll(parts(nested));
            } else {
                leaves.add(part);
            }
        }
        return leaves;
    }

    /** Every text part, however deeply the multiparts are nested, with LF line breaks. */
    private static String texts(Multipart multipart) throws Exception {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < multipart.getCount(); i++) {
            Object content = multipart.getBodyPart(i).getContent();
            if (content instanceof Multipart nested) {
                all.append(texts(nested));
            } else {
                all.append(content.toString().replace("\r\n", "\n")).append('\n'); // MIME text uses CRLF
            }
        }
        return all.toString();
    }
}
