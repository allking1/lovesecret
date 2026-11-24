package com.project.lovesecret.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Machine-checked part of {@code .claude/rules/frontend.md}: user data must never become code (XSS),
 * and pages must work under the Content-Security-Policy {@code script-src 'self'}. Scans the static
 * sources as text; comments are stripped first so a rule may be mentioned in a comment.
 */
class FrontendSafetyTest {

    private static final Path STATIC = Path.of("src/main/resources/static");

    /** Script sinks that turn a string into markup or code. Reading {@code innerHTML} is harmless. */
    private static final Map<String, Pattern> FORBIDDEN_IN_JS = Map.of(
            "assigning innerHTML/outerHTML", Pattern.compile("\\.(innerHTML|outerHTML)\\s*\\+?="),
            "insertAdjacentHTML", Pattern.compile("insertAdjacentHTML\\s*\\("),
            "document.write", Pattern.compile("document\\.write(ln)?\\s*\\("),
            "eval", Pattern.compile("(?<![\\w.])eval\\s*\\("),
            "new Function", Pattern.compile("new\\s+Function\\s*\\("),
            "string timer", Pattern.compile("set(Timeout|Interval)\\s*\\(\\s*['\"`]"),
            "createContextualFragment", Pattern.compile("createContextualFragment\\s*\\("),
            "javascript: URL", Pattern.compile("javascript:", Pattern.CASE_INSENSITIVE));

    private static final Map<String, Pattern> FORBIDDEN_IN_HTML = Map.of(
            "inline <script> (blocked by CSP; use a module file)",
                    Pattern.compile("<script(?![^>]*\\bsrc=)[^>]*>\\s*\\S", Pattern.CASE_INSENSITIVE),
            "inline event handler attribute", Pattern.compile("<[^>]+\\son[a-z]+\\s*=", Pattern.CASE_INSENSITIVE),
            "javascript: URL", Pattern.compile("javascript:", Pattern.CASE_INSENSITIVE));

    private static final Pattern JS_COMMENTS = Pattern.compile("/\\*.*?\\*/|(?<![:'\"\\\\])//[^\\n]*", Pattern.DOTALL);
    private static final Pattern HTML_COMMENTS = Pattern.compile("<!--.*?-->", Pattern.DOTALL);

    @Test
    void scriptsUseNoStringToCodeSinks() throws IOException {
        assertThat(violations(".js", JS_COMMENTS, FORBIDDEN_IN_JS)).isEmpty();
    }

    @Test
    void pagesHaveNoInlineScriptsOrHandlers() throws IOException {
        assertThat(violations(".html", HTML_COMMENTS, FORBIDDEN_IN_HTML)).isEmpty();
    }

    /** The scanner itself must catch what it claims to, or a green test means nothing. */
    @Test
    void detectsForbiddenPatterns() {
        assertThat(matches(FORBIDDEN_IN_JS, "node.innerHTML = data;")).isTrue();
        assertThat(matches(FORBIDDEN_IN_JS, "node.innerHTML += data;")).isTrue();
        assertThat(matches(FORBIDDEN_IN_JS, "const code = example.innerHTML;")).isFalse();
        assertThat(matches(FORBIDDEN_IN_JS, "setTimeout('run()', 10)")).isTrue();
        assertThat(matches(FORBIDDEN_IN_JS, "setTimeout(run, 10)")).isFalse();
        assertThat(matches(FORBIDDEN_IN_HTML, "<script>alert(1)</script>")).isTrue();
        assertThat(matches(FORBIDDEN_IN_HTML, "<script type=\"module\" src=\"/js/a.js\"></script>"))
                .isFalse();
        assertThat(matches(FORBIDDEN_IN_HTML, "<button onclick=\"go()\">")).isTrue();
        assertThat(matches(FORBIDDEN_IN_HTML, "<a href=\"/online.html\">")).isFalse();
        assertThat(matches(FORBIDDEN_IN_JS, "link.href = 'javascript:alert(1)';"))
                .isTrue();
    }

    private static List<String> violations(String extension, Pattern comments, Map<String, Pattern> rules)
            throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(STATIC)) {
            for (Path file : files.filter(p -> p.toString().endsWith(extension)).toList()) {
                String source = comments.matcher(Files.readString(file, StandardCharsets.UTF_8))
                        .replaceAll("");
                rules.forEach((name, pattern) -> {
                    if (pattern.matcher(source).find()) {
                        found.add(STATIC.relativize(file) + ": " + name);
                    }
                });
            }
        }
        return found;
    }

    private static boolean matches(Map<String, Pattern> rules, String source) {
        return rules.values().stream().anyMatch(p -> p.matcher(source).find());
    }
}
