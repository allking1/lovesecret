package com.project.lovesecret.notification.service;

import com.project.lovesecret.auth.api.EmailRecipient;
import com.project.lovesecret.common.config.AppProperties;
import com.project.lovesecret.common.mail.EmailMessage;
import com.project.lovesecret.common.mail.InlineImage;
import com.project.lovesecret.notification.api.NotificationType;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Builds the e-mail of a notification (BR-NT-2) from the templates in {@code resources/mail/}: an HTML part and a
 * plain-text part with the same words.
 *
 * <p>Thymeleaf escapes every value written with {@code th:text} / {@code th:href}, so an event named
 * {@code <b>Anh</b>} shows as text and cannot inject HTML into the e-mail (the server-side twin of the frontend's
 * {@code textContent} rule, SPEC §7.1). Only the core engine is used: no web views, no Spring Boot auto-configuration.
 *
 * <p>The handwritten header is a picture attached to the message ({@code cid:}): e-mail clients have no web fonts.
 */
@Component
public class NotificationEmailComposer {

    static final String TEMPLATE = "notification";

    /** Ribbon, wax seal and "LoveSecret" in Dancing Script, drawn at twice its 544 px width for sharp screens. */
    static final InlineImage HEADER =
            new InlineImage("lovesecret-header", new ClassPathResource("mail/images/header.png"), "image/png");

    private final TemplateEngine engine;
    private final URI publicUrl;

    public NotificationEmailComposer(AppProperties app) {
        this.engine = templateEngine();
        // Ends with "/" so that relative pages keep any path the app is served under (https://host/app/…).
        String base = app.publicUrl().toString();
        this.publicUrl = URI.create(base.endsWith("/") ? base : base + "/");
    }

    /**
     * @param content the notification's sentence (BR-NT-4), e.g. "Ngày mai là “Yêu nhau” tròn 100 ngày."
     * @throws IllegalArgumentException for a kind that is not e-mailed (BR-NT-2)
     */
    public EmailMessage compose(EmailRecipient to, NotificationType type, String content) {
        EmailLink link = linkOf(type);
        Context context = new Context();
        context.setVariables(Map.of(
                "name", to.displayName(),
                "content", content,
                "linkUrl", publicUrl.resolve(link.path()).toString(),
                "linkLabel", link.label()));
        return new EmailMessage(
                to.email(),
                subjectOf(content),
                engine.process(TEMPLATE + ".txt", context),
                engine.process(TEMPLATE + ".html", context),
                List.of(HEADER));
    }

    /** The subject is the notification's sentence without its final period: "Ngày mai là “Yêu nhau” tròn 100 ngày". */
    static String subjectOf(String content) {
        String line = content.strip().replaceAll("\\s+", " ");
        return line.endsWith(".") ? line.substring(0, line.length() - 1) : line;
    }

    /** The page an e-mail leads to, by kind (like {@code js/notice.js} NOTICE_TARGETS in the web app, BR-NT-5). */
    static EmailLink linkOf(NotificationType type) {
        if (type == NotificationType.EVENT_REMINDER) {
            return new EmailLink("event/events.html", "Xem sự kiện");
        }
        throw new IllegalArgumentException(type + " is not e-mailed (BR-NT-2)");
    }

    /** @param path relative to {@code app.public-url}, without a leading slash */
    record EmailLink(String path, String label) {}

    private static TemplateEngine templateEngine() {
        TemplateEngine engine = new TemplateEngine();
        engine.addTemplateResolver(resolver("*.html", TemplateMode.HTML, 1));
        engine.addTemplateResolver(resolver("*.txt", TemplateMode.TEXT, 2));
        return engine;
    }

    private static ClassLoaderTemplateResolver resolver(String pattern, TemplateMode mode, int order) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("mail/");
        resolver.setResolvablePatterns(Set.of(pattern));
        resolver.setTemplateMode(mode);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setCheckExistence(true);
        resolver.setOrder(order);
        return resolver;
    }
}
