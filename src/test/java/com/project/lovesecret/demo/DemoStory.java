package com.project.lovesecret.demo;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.Yaml;

/**
 * The demo story ({@code demo/demo-story.yml}), parsed. Times stay as written ("-495 22:40", "now-30m") and are
 * resolved against T0 by {@link Times} when the story is played, so the same file always ends "today".
 */
record DemoStory(Map<String, Account> accounts, Chapter chapter1, Chapter chapter2) {

    record Account(String email, String password, String displayName) {}

    record Register(String who, String at) {}

    record Pair(String sender, String sentAt, String acceptedAt) {}

    /** {@code savedAt} is when the partner saves it (BR-DI-4), or null. */
    record Diary(String key, String author, String at, String content, boolean draft, String savedAt) {}

    record Gift(String from, String at, int amount, String message) {}

    /** Written PRIVATE at {@code at}, then each step in order (BR-SC-1…13). */
    record Secret(String key, String author, String at, String title, String content, List<Step> steps) {}

    /** {@code action}: seal, reprice, withdraw (author); open, save (partner); delete (author). */
    record Step(String at, String action, Integer price) {}

    record Event(String owner, String createdAt, String name, String countType, String origin) {}

    /** {@code restoredAt} null: the couple runs out its pause and ENDS. */
    record Breakup(String by, String at, String restoredAt) {}

    record Status(String who, String at, String content) {}

    record Chapter(
            List<Register> register,
            Pair pair,
            List<Diary> diary,
            List<Gift> gifts,
            List<Secret> secrets,
            List<Event> events,
            Breakup breakup,
            String markAllReadAt,
            List<Status> statuses) {}

    String partnerOf(String who) {
        return accounts.keySet().stream()
                .filter(key -> !key.equals(who))
                .findFirst()
                .orElseThrow();
    }

    static DemoStory load(String resource) {
        try (InputStream in = DemoStory.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + resource);
            }
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Account> accounts = new LinkedHashMap<>();
            map(root, "accounts").forEach((key, value) -> accounts.put(key, account(cast(value))));
            return new DemoStory(accounts, chapter(map(root, "chapter1")), chapter(map(root, "chapter2")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Account account(Map<String, Object> m) {
        return new Account(str(m, "email"), str(m, "password"), str(m, "displayName"));
    }

    private static Chapter chapter(Map<String, Object> m) {
        Map<String, Object> pair = map(m, "pair");
        Map<String, Object> breakup = m.containsKey("breakup") ? map(m, "breakup") : null;
        return new Chapter(
                list(m, "register").stream()
                        .map(r -> new Register(str(r, "who"), str(r, "at")))
                        .toList(),
                new Pair(str(pair, "sender"), str(pair, "sentAt"), str(pair, "acceptedAt")),
                list(m, "diary").stream()
                        .map(d -> new Diary(
                                str(d, "key"),
                                str(d, "author"),
                                str(d, "at"),
                                str(d, "content"),
                                Boolean.TRUE.equals(d.get("draft")),
                                d.containsKey("savedBy") ? str(map(d, "savedBy"), "at") : null))
                        .toList(),
                list(m, "gifts").stream()
                        .map(g -> new Gift(
                                str(g, "from"), str(g, "at"), ((Number) g.get("amount")).intValue(), str(g, "message")))
                        .toList(),
                list(m, "secrets").stream().map(DemoStory::secret).toList(),
                list(m, "events").stream()
                        .map(e -> new Event(
                                str(e, "owner"),
                                str(e, "createdAt"),
                                str(e, "name"),
                                str(e, "countType"),
                                str(e, "origin")))
                        .toList(),
                breakup == null
                        ? null
                        : new Breakup(str(breakup, "by"), str(breakup, "at"), str(breakup, "restoredAt")),
                str(m, "markAllReadAt"),
                list(m, "statuses").stream()
                        .map(s -> new Status(str(s, "who"), str(s, "at"), str(s, "content")))
                        .toList());
    }

    private static Secret secret(Map<String, Object> s) {
        List<Step> steps = list(s, "steps").stream()
                .map(step -> new Step(
                        str(step, "at"),
                        str(step, "do"),
                        step.get("price") == null ? null : ((Number) step.get("price")).intValue()))
                .toList();
        return new Secret(str(s, "key"), str(s, "author"), str(s, "at"), str(s, "title"), str(s, "content"), steps);
    }

    private static String str(Map<String, Object> m, String key) {
        Object value = m.get(key);
        return value == null ? null : value.toString();
    }

    private static Map<String, Object> map(Map<String, Object> m, String key) {
        return cast(m.get(key));
    }

    private static List<Map<String, Object>> list(Map<String, Object> m, String key) {
        Object value = m.get(key);
        return value == null ? List.of() : cast(value);
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }

    /**
     * Resolves the story's times against T0, in the business timezone. "-495 22:40" is 495 days before today at
     * 22:40; "now-30m" is 30 minutes before T0 but never before today's 00:01, so "today" stays today.
     */
    record Times(Instant t0, ZoneId zone) {

        LocalDate today() {
            return LocalDate.ofInstant(t0, zone);
        }

        Instant at(String text) {
            Instant instant;
            if (text.startsWith("now-")) {
                Duration back = Duration.parse("PT" + text.substring(4).toUpperCase());
                Instant floor = today().atTime(0, 1).atZone(zone).toInstant();
                instant = t0.minus(back).isBefore(floor) ? floor : t0.minus(back);
            } else {
                String[] parts = text.split(" ");
                long daysAgo = -Long.parseLong(parts[0]);
                instant = today().minusDays(daysAgo)
                        .atTime(LocalTime.parse(parts[1]))
                        .atZone(zone)
                        .toInstant();
            }
            if (!instant.isBefore(t0)) {
                throw new IllegalStateException("\"" + text + "\" is not in the past; run the seeder after 00:05");
            }
            return instant;
        }

        /** "-496" (days before today), "today@2004" (today's day and month in 2004) or an ISO date. */
        LocalDate origin(String text) {
            if (text.startsWith("today@")) {
                LocalDate today = today();
                return LocalDate.of(Integer.parseInt(text.substring(6)), today.getMonth(), today.getDayOfMonth());
            }
            if (text.startsWith("-")) {
                return today().minusDays(-Long.parseLong(text));
            }
            return LocalDate.parse(text);
        }

        LocalDate dateOf(Instant instant) {
            return LocalDate.ofInstant(instant, zone);
        }
    }
}
