package com.project.lovesecret.demo;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.breakup.service.CoupleEndingJob;
import com.project.lovesecret.demo.DemoStory.Chapter;
import com.project.lovesecret.demo.DemoStory.Diary;
import com.project.lovesecret.demo.DemoStory.Gift;
import com.project.lovesecret.demo.DemoStory.Secret;
import com.project.lovesecret.demo.DemoStory.Step;
import com.project.lovesecret.demo.DemoStory.Times;
import com.project.lovesecret.event.service.EventReminderJob;
import com.project.lovesecret.support.BrowserSession;
import com.project.lovesecret.support.CleanDatabaseExtension;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.MutableClockConfiguration;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fills the <b>dev</b> database with the demo couple Gia and Quỳnh, from {@code demo/demo-story.yml}.
 *
 * <p>Not a test, and skipped by {@code ./mvnw test}. Run it with the app stopped and Docker running:
 * <pre>./mvnw test -Dtest=DemoDataSeeder -Ddemo.seed=true</pre>
 *
 * <p>Every action goes through the real REST API (validation, security, CSRF, locks, services), with the
 * {@link MutableClock} set to the moment the story gives it, so the data is what the app itself would have
 * written over those 700 days: balances, daily quotas, states, notifications and archives all come from the
 * business code. Any call that fails stops the run. The story is played backwards from T0 (now), so running it
 * again on the morning of a demo makes the 24-hour Status and the "3 days to go" milestones current.
 *
 * <p>It <b>empties every table</b> of the dev database first. E-mails are only logged ({@code app.mail.delivery=log}),
 * even if {@code .env} says otherwise: gia@gmail.com and quynh@gmail.com belong to real strangers.
 */
@EnabledIfSystemProperty(named = "demo.seed", matches = "true")
@ActiveProfiles("dev")
@SpringBootTest(
        properties = {
            "spring.docker.compose.skip.in-tests=false", // the dev database from compose.yaml, not Testcontainers
            "app.scheduling.enabled=false", // jobs run at story times, called below
            "app.mail.delivery=log",
            "logging.level.org.hibernate.SQL=warn",
            "logging.level.com.project.lovesecret=info"
        })
@AutoConfigureMockMvc
@Import(MutableClockConfiguration.class)
class DemoDataSeeder {

    private static final String STORY = "demo/demo-story.yml";

    /** The ENDED job runs every few minutes; the story lets it run 5 minutes after the pause runs out. */
    private static final Duration ENDING_JOB_DELAY = Duration.ofMinutes(5);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private EventReminderJob reminderJob;

    @Autowired
    private CoupleEndingJob endingJob;

    @Value("${breakup.pause-duration}")
    private Duration pauseDuration;

    @Value("${event.reminder-time}")
    private LocalTime reminderTime;

    private final List<Action> timeline = new ArrayList<>();
    private final Map<String, MockHttpSession> sessions = new HashMap<>();
    private final Map<String, Long> diaryIds = new HashMap<>();
    private final Map<String, Long> secretIds = new HashMap<>();
    private final Map<String, Integer> secretPrices = new HashMap<>();
    private final List<OwnedEvent> events = new ArrayList<>();
    private final List<String> report = new ArrayList<>();

    private DemoStory story;
    private Times times;

    /** One API call (or job run) at one moment of the story; {@code order} keeps the file's order on ties. */
    private record Action(Instant at, int order, String label, Runnable task) {}

    @FunctionalInterface
    private interface Call {
        void run() throws Exception;
    }

    private record OwnedEvent(String owner, long id, String name) {}

    @Test
    void seed() throws Exception {
        story = DemoStory.load(STORY);
        times = new Times(Instant.now().truncatedTo(ChronoUnit.MICROS), clock.getZone());
        requireLocalDatabase();
        CleanDatabaseExtension.emptyAllTables(dataSource);

        planChapter(story.chapter1());
        planChapter(story.chapter2());
        play();

        clock.setInstant(times.t0());
        verify();
        System.out.println(String.join(System.lineSeparator(), report));
    }

    // ------------------------------------------------------------------------------------------- planning

    private void planChapter(Chapter chapter) {
        chapter.register().forEach(r -> add(r.at(), "register " + r.who(), () -> register(r.who())));
        planPairing(chapter);
        chapter.diary().forEach(this::planDiary);
        chapter.gifts().forEach(this::planGift);
        chapter.secrets().forEach(this::planSecret);
        chapter.events().forEach(e -> add(e.createdAt(), "event " + e.name(), () -> createEvent(e)));
        planBreakup(chapter);
        if (!chapter.events().isEmpty()) {
            planReminderJob(chapter);
        }
        if (chapter.markAllReadAt() != null) {
            story.accounts()
                    .keySet()
                    .forEach(who -> add(chapter.markAllReadAt(), "read all " + who, () -> readAll(who)));
        }
        chapter.statuses()
                .forEach(s -> add(
                        s.at(),
                        "status " + s.who(),
                        () -> sendJson(s.who(), put("/api/statuses/me"), "content", s.content())));
    }

    private void planPairing(Chapter chapter) {
        String sender = chapter.pair().sender();
        String receiver = story.partnerOf(sender);
        long[] requestId = new long[1];
        add(chapter.pair().sentAt(), "pair request " + sender, () -> {
            String code = JsonPath.read(send(receiver, get("/api/users/me/pair-code")), "$.pairCode");
            requestId[0] = id(sendJson(sender, post("/api/pair-requests"), "pairCode", code));
        });
        add(
                chapter.pair().acceptedAt(),
                "accept " + receiver,
                () -> send(receiver, post("/api/pair-requests/" + requestId[0] + "/accept")));
    }

    private void planDiary(Diary entry) {
        String url = entry.draft() ? "/api/diary-entries/drafts" : "/api/diary-entries";
        add(
                entry.at(),
                "diary " + entry.key(),
                () -> diaryIds.put(entry.key(), id(sendJson(entry.author(), post(url), "content", entry.content()))));
        if (entry.savedAt() != null) {
            add(
                    entry.savedAt(),
                    "save diary " + entry.key(),
                    () -> save(story.partnerOf(entry.author()), "DIARY_ENTRY", diaryIds.get(entry.key())));
        }
    }

    private void planGift(Gift gift) {
        add(
                gift.at(),
                "gift from " + gift.from(),
                () -> sendJson(
                        gift.from(), post("/api/star-gifts"), "amount", gift.amount(), "message", gift.message()));
    }

    private void planSecret(Secret secret) {
        add(
                secret.at(),
                "secret " + secret.key(),
                () -> secretIds.put(
                        secret.key(),
                        id(sendJson(
                                secret.author(),
                                post("/api/secrets"),
                                "title",
                                secret.title(),
                                "content",
                                secret.content()))));
        for (Step step : secret.steps()) {
            add(step.at(), step.action() + " secret " + secret.key(), secretStep(secret, step));
        }
    }

    /** BR-SC-2…13: the author seals, reprices, withdraws and deletes; the partner opens and saves. */
    private Call secretStep(Secret secret, Step step) {
        String author = secret.author();
        String partner = story.partnerOf(author);
        String key = secret.key();
        return switch (step.action()) {
            case "seal", "reprice" ->
                () -> {
                    sendJson(author, put("/api/secrets/" + secretIds.get(key) + "/price"), "price", step.price());
                    secretPrices.put(key, step.price());
                };
            case "withdraw" ->
                () -> {
                    send(author, delete("/api/secrets/" + secretIds.get(key) + "/price"));
                    secretPrices.remove(key);
                };
            case "open" ->
                () -> sendJson(
                        partner, post("/api/secrets/" + secretIds.get(key) + "/open"), "price", secretPrices.get(key));
            case "save" -> () -> save(partner, "SECRET", secretIds.get(key));
            case "delete" -> () -> send(author, delete("/api/secrets/" + secretIds.get(key)));
            default -> throw new IllegalArgumentException("Unknown secret step \"" + step.action() + "\" in " + key);
        };
    }

    private void planBreakup(Chapter chapter) {
        if (chapter.breakup() == null) {
            return;
        }
        String by = chapter.breakup().by();
        add(chapter.breakup().at(), "breakup by " + by, () -> send(by, post("/api/couples/current/breakup")));
        if (chapter.breakup().restoredAt() != null) {
            add(
                    chapter.breakup().restoredAt(),
                    "restore by " + by,
                    () -> send(by, post("/api/couples/current/restore")));
        } else {
            Instant jobAt = times.at(chapter.breakup().at()).plus(pauseDuration).plus(ENDING_JOB_DELAY);
            add(
                    jobAt,
                    "ending job",
                    () -> assertThat(endingJob.endOverdue()).as("couples ended").isEqualTo(1));
        }
    }

    /** BR-EV-9: the reminder job ran every day at event.reminder-time since the couple formed. */
    private void planReminderJob(Chapter chapter) {
        LocalDate first = times.dateOf(times.at(chapter.pair().acceptedAt())).plusDays(1);
        for (LocalDate day = first; !day.isAfter(times.today()); day = day.plusDays(1)) {
            Instant at = day.atTime(reminderTime).atZone(times.zone()).toInstant();
            if (at.isBefore(times.t0())) {
                add(at, "reminder job " + day, () -> reminderJob.remindDue());
            }
        }
    }

    private void add(String at, String label, Call call) {
        add(times.at(at), label, call);
    }

    private void add(Instant at, String label, Call call) {
        if (!at.isBefore(times.t0())) {
            throw new IllegalStateException(label + " is not in the past");
        }
        timeline.add(new Action(at, timeline.size(), label, () -> {
            try {
                call.run();
            } catch (Exception e) {
                throw new IllegalStateException(label + " at " + at + " failed: " + e.getMessage(), e);
            }
        }));
    }

    private void play() {
        timeline.sort(Comparator.comparing(Action::at).thenComparingInt(Action::order));
        for (Action action : timeline) {
            clock.setInstant(action.at());
            action.task().run();
        }
        report.add("Played " + timeline.size() + " actions, T0 = " + times.t0().atZone(times.zone()));
    }

    // ------------------------------------------------------------------------------------------- API calls

    private void register(String who) throws Exception {
        DemoStory.Account account = story.accounts().get(who);
        MvcResult result = mvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(
                                "email",
                                account.email(),
                                "password",
                                account.password(),
                                "displayName",
                                account.displayName(),
                                "rememberMe",
                                false)))
                .andReturn();
        body(result);
        sessions.put(who, (MockHttpSession) result.getRequest().getSession(false));
    }

    private void createEvent(DemoStory.Event event) throws Exception {
        String body = sendJson(
                event.owner(),
                post("/api/events"),
                "name",
                event.name(),
                "originDate",
                times.origin(event.origin()).toString(),
                "countType",
                event.countType());
        events.add(new OwnedEvent(event.owner(), id(body), event.name()));
    }

    private void save(String who, String sourceType, long sourceId) throws Exception {
        sendJson(who, post("/api/saved-items"), "sourceType", sourceType, "sourceId", sourceId);
    }

    /** BR-NT-5: "mark all read" up to the newest notification on the first page. */
    private void readAll(String who) throws Exception {
        List<Number> ids = JsonPath.read(send(who, get("/api/notifications")), "$.items[*].id");
        if (!ids.isEmpty()) {
            sendJson(
                    who,
                    post("/api/notifications/read-all"),
                    "upToId",
                    ids.getFirst().longValue());
        }
    }

    private String sendJson(String who, MockHttpServletRequestBuilder request, Object... keysAndValues)
            throws Exception {
        return send(who, request.contentType(MediaType.APPLICATION_JSON).content(json(keysAndValues)));
    }

    private String send(String who, MockHttpServletRequestBuilder request) throws Exception {
        return body(perform(who, request));
    }

    private MvcResult perform(String who, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(BrowserSession.of(sessions.get(who))).with(csrf()))
                .andReturn();
    }

    private static String body(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        int status = result.getResponse().getStatus();
        if (status >= 300) {
            throw new IllegalStateException("HTTP " + status + " " + body);
        }
        return body;
    }

    private static long id(String body) {
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void requireLocalDatabase() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            if (!url.contains("//localhost") && !url.contains("//127.0.0.1")) {
                throw new IllegalStateException("Refusing to empty a non-local database: " + url);
            }
        }
    }

    // ------------------------------------------------------------------------------------------- checks

    /** What each person sees at T0, checked against what the story implies. */
    private void verify() throws Exception {
        Chapter now = story.chapter2();
        verifyCouple(now);
        for (String who : story.accounts().keySet()) {
            String partner = story.partnerOf(who);
            report.add("---- " + story.accounts().get(who).displayName());
            verifyWallet(now, who, partner);
            verifyDiary(now, who);
            verifySecrets(now, who, partner);
            verifySaved(now, who, partner);
            verifyArchive(story.chapter1(), who, partner);
            verifyEvents(who, partner);
            verifyStatus(now, who, partner);
            long unread =
                    ((Number) JsonPath.read(send(who, get("/api/notifications/unread-count")), "$.count")).longValue();
            report.add("unread notifications: " + unread);
        }
    }

    private void verifyCouple(Chapter now) throws Exception {
        String body = send(now.pair().sender(), get("/api/couples/current"));
        LocalDate startedOn = times.dateOf(times.at(now.pair().acceptedAt()));
        long expectedDay = ChronoUnit.DAYS.between(startedOn, times.today()) + 1;
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("ACTIVE");
        assertThat(((Number) JsonPath.read(body, "$.dayNumber")).longValue()).isEqualTo(expectedDay);
        report.add("couple ACTIVE, day " + expectedDay);
    }

    /** BR-SG-2, BR-SG-3, BR-SC-7: received minus what was paid to open, and today's gifts. */
    private void verifyWallet(Chapter now, String who, String partner) throws Exception {
        int received = now.gifts().stream()
                .filter(g -> g.from().equals(partner))
                .mapToInt(Gift::amount)
                .sum();
        int spent = now.secrets().stream()
                .filter(s -> s.author().equals(partner))
                .mapToInt(DemoDataSeeder::pricePaid)
                .sum();
        int givenToday = now.gifts().stream()
                .filter(g ->
                        g.from().equals(who) && times.dateOf(times.at(g.at())).equals(times.today()))
                .mapToInt(Gift::amount)
                .sum();
        String wallet = send(who, get("/api/star-wallets/me"));
        int dailyLimit = JsonPath.read(wallet, "$.dailyLimit");
        assertThat((int) JsonPath.read(wallet, "$.balance"))
                .as(who + " balance")
                .isEqualTo(received - spent);
        assertThat((int) JsonPath.read(wallet, "$.totalReceived"))
                .as(who + " total")
                .isEqualTo(received);
        assertThat((int) JsonPath.read(wallet, "$.remainingToday"))
                .as(who + " remaining today")
                .isEqualTo(dailyLimit - givenToday);
        report.add("wallet " + (received - spent) + " stars (received " + received + "), can still give "
                + (dailyLimit - givenToday) + " today");
    }

    private void verifyDiary(Chapter now, String who) throws Exception {
        long published = now.diary().stream().filter(d -> !d.draft()).count();
        long drafts = now.diary().stream()
                .filter(d -> d.draft() && d.author().equals(who))
                .count();
        assertThat(countAll(who, "/api/diary-entries")).as(who + " timeline").isEqualTo(published);
        assertThat(countAll(who, "/api/diary-entries/drafts"))
                .as(who + " drafts")
                .isEqualTo(drafts);
        report.add("diary: " + published + " on the timeline, " + drafts + " draft(s)");
    }

    /** BR-SC-1, BR-SC-2, BR-SC-12: the partner's PRIVATE ones stay hidden (404), deleted ones are gone. */
    private void verifySecrets(Chapter now, String who, String partner) throws Exception {
        long own = now.secrets().stream()
                .filter(s -> s.author().equals(who) && !finalState(s).equals("DELETED"))
                .count();
        List<Secret> partners =
                now.secrets().stream().filter(s -> s.author().equals(partner)).toList();
        long visible = partners.stream()
                .filter(s -> List.of("SEALED", "OPENED").contains(finalState(s)))
                .count();
        assertThat(countAll(who, "/api/secrets", "author", "ME"))
                .as(who + " own secrets")
                .isEqualTo(own);
        assertThat(countAll(who, "/api/secrets", "author", "PARTNER"))
                .as(who + " partner secrets")
                .isEqualTo(visible);
        for (Secret hidden : partners) {
            if (List.of("PRIVATE", "DELETED").contains(finalState(hidden))) {
                assertThat(statusOf(who, get("/api/secrets/" + secretIds.get(hidden.key()))))
                        .as(who + " reading " + hidden.key())
                        .isEqualTo(404);
            }
        }
        report.add("secrets: " + own + " own, " + visible + " of the partner's visible");
    }

    private void verifySaved(Chapter now, String who, String partner) throws Exception {
        long diary = now.diary().stream()
                .filter(d -> d.author().equals(partner) && d.savedAt() != null)
                .count();
        long secrets = now.secrets().stream()
                .filter(s -> s.author().equals(partner) && hasStep(s, "save"))
                .count();
        assertThat(countAll(who, "/api/saved-items")).as(who + " saved").isEqualTo(diary + secrets);
        report.add("saved: " + diary + " diary page(s), " + secrets + " secret(s)");
    }

    /** BR-BR-4: own writing not deleted, plus the partner's writing that was saved. */
    private void verifyArchive(Chapter ended, String who, String partner) throws Exception {
        long diary = ended.diary().stream()
                .filter(d -> d.author().equals(who)
                        || d.savedAt() != null && d.author().equals(partner))
                .count();
        long secrets = ended.secrets().stream()
                .filter(s -> s.author().equals(who) && !finalState(s).equals("DELETED")
                        || s.author().equals(partner) && hasStep(s, "save"))
                .count();
        List<Number> archives = JsonPath.read(send(who, get("/api/archives")), "$.items[*].id");
        assertThat(archives).as(who + " archives").hasSize(1);
        String archive = send(who, get("/api/archives/" + archives.getFirst()));
        assertThat(((Number) JsonPath.read(archive, "$.diaryCount")).longValue())
                .isEqualTo(diary);
        assertThat(((Number) JsonPath.read(archive, "$.secretCount")).longValue())
                .isEqualTo(secrets);
        report.add("Kỷ niệm: " + diary + " diary page(s), " + secrets + " secret(s)");
    }

    /** BR-EV-1: the partner's events answer 404. */
    private void verifyEvents(String who, String partner) throws Exception {
        String body = send(who, get("/api/events"));
        List<Map<String, Object>> items = JsonPath.read(body, "$.items");
        assertThat(items).hasSize((int)
                events.stream().filter(e -> e.owner().equals(who)).count());
        for (Map<String, Object> item : items) {
            Map<?, ?> next = (Map<?, ?>) item.get("nextMilestone");
            report.add("event \"" + item.get("name") + "\": " + next.get("ordinal") + " in " + next.get("daysUntil")
                    + " day(s)");
        }
        for (OwnedEvent event : events) {
            if (event.owner().equals(partner)) {
                assertThat(statusOf(who, get("/api/events/" + event.id())))
                        .as(who + " reading " + event.name())
                        .isEqualTo(404);
            }
        }
    }

    private void verifyStatus(Chapter now, String who, String partner) throws Exception {
        String body = send(who, get("/api/statuses"));
        assertThat((String) JsonPath.read(body, "$.mine.content")).isEqualTo(statusOf(now, who));
        assertThat((String) JsonPath.read(body, "$.partner.content")).isEqualTo(statusOf(now, partner));
    }

    private static String statusOf(Chapter chapter, String who) {
        return chapter.statuses().stream()
                .filter(s -> s.who().equals(who))
                .findFirst()
                .orElseThrow()
                .content();
    }

    private long countAll(String who, String path, String... params) throws Exception {
        long total = 0;
        String cursor = null;
        do {
            MockHttpServletRequestBuilder request = get(path);
            for (int i = 0; i < params.length; i += 2) {
                request.param(params[i], params[i + 1]);
            }
            if (cursor != null) {
                request.param("cursor", cursor);
            }
            String body = send(who, request);
            total += ((List<?>) JsonPath.read(body, "$.items")).size();
            cursor = Boolean.TRUE.equals(JsonPath.read(body, "$.hasMore")) ? JsonPath.read(body, "$.nextCursor") : null;
        } while (cursor != null);
        return total;
    }

    private int statusOf(String who, MockHttpServletRequestBuilder request) throws Exception {
        return perform(who, request).getResponse().getStatus();
    }

    /** The state the steps leave: PRIVATE, SEALED, OPENED or DELETED (SPEC 4.4). */
    private static String finalState(Secret secret) {
        String state = "PRIVATE";
        for (Step step : secret.steps()) {
            state = switch (step.action()) {
                case "seal" -> "SEALED";
                case "withdraw" -> "PRIVATE";
                case "open" -> "OPENED";
                case "delete" -> "DELETED";
                default -> state;
            };
        }
        return state;
    }

    /** The price in force when the partner opened it (BR-SC-7, BR-SC-8), 0 if never opened. */
    private static int pricePaid(Secret secret) {
        Integer price = null;
        for (Step step : secret.steps()) {
            switch (step.action()) {
                case "seal", "reprice" -> price = step.price();
                case "withdraw" -> price = null;
                case "open" -> {
                    return price;
                }
                default -> {}
            }
        }
        return 0;
    }

    private static boolean hasStep(Secret secret, String action) {
        return secret.steps().stream().anyMatch(step -> step.action().equals(action));
    }
}
