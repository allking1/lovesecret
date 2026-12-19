package com.project.lovesecret.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.auth.api.EmailRecipient;
import com.project.lovesecret.common.config.AppProperties;
import com.project.lovesecret.common.mail.EmailMessage;
import com.project.lovesecret.common.mail.InlineImage;
import com.project.lovesecret.notification.api.NotificationType;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The e-mail of a notification (BR-NT-2, SPEC §7.4), built without Spring. */
class NotificationEmailComposerTest {

    private static final EmailRecipient LAN = new EmailRecipient("lan@mail.com", "Lan");
    private static final String REMINDER = "Ngày mai là “Sinh nhật em” (14/02).";
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9A-Fa-f]{6}\\b");
    private static final Pattern CID = Pattern.compile("cid:([A-Za-z0-9._@-]+)");
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final NotificationEmailComposer composer = new NotificationEmailComposer(
            new AppProperties(ZoneId.of("Asia/Ho_Chi_Minh"), URI.create("https://ls.test")));

    @Test
    void BR_EV_7_reminderEmail_carriesTheSentenceTheNameAndTheLink() {
        EmailMessage email = composer.compose(LAN, NotificationType.EVENT_REMINDER, REMINDER);

        assertThat(email.to()).isEqualTo("lan@mail.com");
        assertThat(email.subject()).isEqualTo("Ngày mai là “Sinh nhật em” (14/02)");
        assertThat(email.text())
                .isEqualTo("Lan ơi,\n\n" + REMINDER + "\n\nXem sự kiện: https://ls.test/event/events.html\n\n"
                        + "--\nThư nhắc từ LoveSecret\n");
        assertThat(email.html())
                .contains("<html lang=\"vi\"", "Lan ơi,", REMINDER, "href=\"https://ls.test/event/events.html\"")
                .doesNotContain(
                        "th:text", "xmlns:th", "Provisional"); // Thymeleaf attributes and template comments are removed
    }

    /** Every picture the HTML shows is attached under that Content-ID, and the attached header is a real PNG. */
    @Test
    void BR_EV_7_reminderEmail_attachesEveryPictureItShows() throws IOException {
        EmailMessage email = composer.compose(LAN, NotificationType.EVENT_REMINDER, REMINDER);

        List<String> shown =
                CID.matcher(email.html()).results().map(m -> m.group(1)).toList();
        assertThat(email.images()).extracting(InlineImage::contentId).containsExactlyInAnyOrderElementsOf(shown);
        assertThat(shown).containsExactly("lovesecret-header");
        for (InlineImage image : email.images()) {
            assertThat(image.contentType()).isEqualTo("image/png");
            try (InputStream in = image.source().getInputStream()) {
                assertThat(in.readNBytes(PNG_SIGNATURE.length)).isEqualTo(PNG_SIGNATURE);
            }
        }
    }

    @Test
    void BR_NT_2_everyEmailedKindHasAPage_andOtherKindsAreRefused() {
        for (NotificationType type : NotificationType.values()) {
            if (type.isEmailed()) {
                assertThat(composer.compose(LAN, type, "Câu.").html()).contains("href=\"https://ls.test/");
            } else {
                assertThatThrownBy(() -> composer.compose(LAN, type, "Câu."))
                        .isInstanceOf(IllegalArgumentException.class);
            }
        }
    }

    @Test
    void link_keepsThePathTheAppIsServedUnder() {
        NotificationEmailComposer underPath = new NotificationEmailComposer(
                new AppProperties(ZoneId.of("Asia/Ho_Chi_Minh"), URI.create("https://ls.test/app")));

        assertThat(underPath
                        .compose(LAN, NotificationType.EVENT_REMINDER, REMINDER)
                        .text())
                .contains("https://ls.test/app/event/events.html");
    }

    @Test
    void subject_dropsTheFinalPeriod_andStaysOneLine() {
        assertThat(NotificationEmailComposer.subjectOf("Còn 3 ngày nữa là “A” tròn 2 năm."))
                .isEqualTo("Còn 3 ngày nữa là “A” tròn 2 năm");
        assertThat(NotificationEmailComposer.subjectOf("Không dấu chấm")).isEqualTo("Không dấu chấm");
        assertThat(NotificationEmailComposer.subjectOf("“Dòng\nhai”.")).isEqualTo("“Dòng hai”");
    }

    @Test
    void displayName_isEscapedInTheHtml() {
        EmailMessage email = composer.compose(
                new EmailRecipient("x@mail.com", "<i>Lan</i>"), NotificationType.EVENT_REMINDER, REMINDER);

        assertThat(email.html()).contains("&lt;i&gt;Lan&lt;/i&gt; ơi,").doesNotContain("<i>Lan");
    }

    /** The template follows the design system: only colours that exist in tokens.css (CLAUDE.md, SPEC §8 1b). */
    @Test
    void template_usesOnlyDesignTokenColours() throws IOException {
        Set<String> tokens = hexColors(resource("static/css/tokens.css"));
        Set<String> used = hexColors(resource("mail/notification.html"));

        assertThat(used).isNotEmpty();
        assertThat(tokens).containsAll(used);
    }

    /**
     * Georgia has no glyphs for the stacked Vietnamese marks (ắ, ế…): browsers then draw the mark beside the
     * letter. The e-mail cannot load Lora, so it names fonts that have them.
     */
    @Test
    void html_namesNoFontWithoutVietnamese() {
        String html =
                composer.compose(LAN, NotificationType.EVENT_REMINDER, REMINDER).html();

        assertThat(html).doesNotContainIgnoringCase("georgia").contains("'Palatino Linotype'");
    }

    private static Set<String> hexColors(String text) {
        Matcher matcher = HEX_COLOR.matcher(text);
        return matcher.results().map(m -> m.group().toUpperCase()).collect(Collectors.toSet());
    }

    private static String resource(String path) throws IOException {
        try (InputStream in =
                NotificationEmailComposerTest.class.getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void BR_NT_2_onlyEventRemindersAreEmailed() {
        assertThat(Arrays.stream(NotificationType.values()).filter(NotificationType::isEmailed))
                .containsExactly(NotificationType.EVENT_REMINDER);
    }
}
