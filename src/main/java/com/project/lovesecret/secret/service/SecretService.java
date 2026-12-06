package com.project.lovesecret.secret.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Texts;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.saved.api.SavableCopy;
import com.project.lovesecret.saved.api.SavedApi;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.secret.dto.OpenedSecretResponse;
import com.project.lovesecret.secret.dto.OwnSecretResponse;
import com.project.lovesecret.secret.dto.SealedSecretResponse;
import com.project.lovesecret.secret.dto.SecretAuthor;
import com.project.lovesecret.secret.dto.SecretResponse;
import com.project.lovesecret.secret.entity.Secret;
import com.project.lovesecret.secret.entity.SecretStatus;
import com.project.lovesecret.secret.repository.SecretRepository;
import com.project.lovesecret.star.api.SpendOutcome;
import com.project.lovesecret.star.api.StarWalletApi;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Secrets (SPEC 5.6). Lock order of every change: the couple row (shared, {@link CoupleApi}, BR-BR-2), then the
 * Secret row ({@code FOR UPDATE}), then the reader's wallet row (opening only, {@link StarWalletApi}); a save holds
 * the couple row, then the Secret row shared, then inserts the copy. One fixed order, so two operations can wait for
 * each other but never in a circle (SPEC §7.2, DATA-MODEL §3.11).
 *
 * <p>Every check (who may see it, who wrote it, its state, the price the reader saw) runs on the row read under its
 * lock, so it cannot be overtaken: an open waiting behind a price change, a withdrawal or a deletion sees the new
 * state and spends nothing (BR-SC-8); two opens of one Secret queue on its row, and the second finds it OPENED.
 *
 * <p>Changes run at READ_COMMITTED: {@link CoupleApi} reads {@code users} before any lock, which under REPEATABLE
 * READ would fix the snapshot; the wallet read after waiting would then show a balance older than the row just
 * locked.
 */
@Service
public class SecretService {

    private final CoupleApi couples;
    private final UserApi users;
    private final SavedApi saved;
    private final StarWalletApi wallets;
    private final NotificationApi notifications;
    private final SecretRepository secrets;
    private final LimitsProperties limits;
    private final Clock clock;

    public SecretService(
            CoupleApi couples,
            UserApi users,
            SavedApi saved,
            StarWalletApi wallets,
            NotificationApi notifications,
            SecretRepository secrets,
            LimitsProperties limits,
            Clock clock) {
        this.couples = couples;
        this.users = users;
        this.saved = saved;
        this.wallets = wallets;
        this.notifications = notifications;
        this.secrets = secrets;
        this.limits = limits;
        this.clock = clock;
    }

    /** BR-SC-1, BR-SC-14: a new Secret, PRIVATE, so the partner does not know it exists. */
    @Transactional
    public OwnSecretResponse write(long me, String title, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2; lands before a breakup or is refused
        Secret secret = secrets.save(Secret.write(couple.coupleId(), me, title(title), Texts.normalize(content), now));
        return own(secret);
    }

    /**
     * {@code ME}: the caller's own Secrets in every state, newest written first. {@code PARTNER}: the partner's
     * SEALED and OPENED ones, most recently sealed first; their PRIVATE ones are never listed (BR-SC-1).
     */
    @Transactional(readOnly = true)
    public PageResponse<SecretResponse> list(long me, SecretAuthor author, String cursor) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        Limit limit = Limit.of(limits.pageSize() + 1); // one extra row tells whether another page exists
        return author == SecretAuthor.ME
                ? page(
                        secrets.findOwnPage(couple.coupleId(), me, afterAt, afterId, limit),
                        couple,
                        Secret::getCreatedAt)
                : page(
                        secrets.findPartnerPage(couple.coupleId(), couple.partnerId(), afterAt, afterId, limit),
                        couple,
                        Secret::getSealedAt);
    }

    /** One Secret; the partner's PRIVATE one reads as missing (BR-SC-1, SPEC §7.1). */
    @Transactional(readOnly = true)
    public SecretResponse get(long me, long secretId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Secret secret = secrets.findByIdAndCoupleId(secretId, couple.coupleId())
                .filter(s -> s.isVisibleTo(me))
                .orElseThrow(SecretService::notFound);
        return view(secret, couple, savedItemIds(couple, List.of(secret)));
    }

    /**
     * BR-SC-3, BR-SC-14: the author changes the title and/or content while PRIVATE or SEALED. The price is untouched,
     * so a reader's pending open is unaffected: it opens whatever the content is when it gets the row (BR-SC-8 guards
     * only the price).
     *
     * @param title {@code null} keeps the title; blank removes it
     * @param content {@code null} keeps the content
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OwnSecretResponse edit(long me, long secretId, String title, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        Secret secret = lockOwn(couple, secretId);
        requireNotOpened(secret, Change.EDIT);
        String newTitle = title == null ? secret.getTitle() : title(title);
        String newContent = content == null ? secret.getContent() : Texts.normalize(content);
        secret.rewrite(newTitle, newContent, now); // written by dirty checking at commit
        return own(secret);
    }

    /**
     * BR-SC-2: a PRIVATE Secret gets its price and becomes SEALED; no notification (BR-NT-3 lists only price
     * changes). BR-SC-4: a SEALED one gets a new price and the reader is notified. The same price again changes
     * nothing and notifies no one (SPEC §10).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OwnSecretResponse setPrice(long me, long secretId, int price) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        Secret secret = lockOwn(couple, secretId);
        switch (secret.getStatus()) {
            case PRIVATE -> secret.seal(price, now);
            case SEALED -> changePrice(secret, couple, price, now);
            case OPENED -> throw alreadyOpened(Change.PRICE);
        }
        return own(secret);
    }

    /**
     * BR-SC-5: SEALED → PRIVATE, the price is cleared and the partner no longer sees it. No notification (BR-NT-4).
     * Already PRIVATE (another tab) is the outcome asked for, so it succeeds without change.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdraw(long me, long secretId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        Secret secret = lockOwn(couple, secretId);
        switch (secret.getStatus()) {
            case PRIVATE -> {} // nothing to withdraw
            case SEALED -> secret.withdraw(now);
            case OPENED -> throw alreadyOpened(Change.WITHDRAW);
        }
    }

    /**
     * BR-SC-6…9: the partner opens a SEALED Secret with the price they saw. In one transaction: the stars are taken
     * (exactly the price, {@code totalReceived} unchanged), the Secret becomes OPENED and the author is notified; if
     * anything fails, nothing happened. Opening one the caller already opened (a second click, another tab) answers
     * with it and spends nothing (SPEC §10).
     *
     * <p>Checked in this order on the locked row: missing or PRIVATE (withdrawn) → 404; the caller's own → 403;
     * OPENED → returned as is; another price → {@code SECRET_PRICE_CHANGED}; too few stars →
     * {@code NOT_ENOUGH_STARS}.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OpenedSecretResponse open(long me, long secretId, int seenPrice) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        Secret secret = lockVisible(couple, secretId);
        if (secret.isWrittenBy(me)) {
            throw new BusinessException(ErrorCode.FORBIDDEN); // one's own Secret is read, not opened
        }
        if (secret.isOpened()) {
            return opened(secret, savedItemIds(couple, List.of(secret)).get(secret.getId()));
        }
        int price = secret.getPrice();
        if (price != seenPrice) {
            throw new BusinessException(ErrorCode.SECRET_PRICE_CHANGED, SecretTexts.priceChangedRefusal(price));
        }
        switch (wallets.spend(couple.coupleId(), me, price)) {
            case SpendOutcome.NotEnough(int balance) ->
                throw new BusinessException(ErrorCode.NOT_ENOUGH_STARS, SecretTexts.notEnoughStars(balance, price));
            case SpendOutcome.Spent _ -> secret.open(now);
        }
        notifications.notify(
                couple.partnerId(),
                NotificationType.SECRET_OPENED,
                SecretTexts.opened(displayName(me), secret.getTitle()),
                now);
        return opened(secret, null); // it could not be saved before it was opened
    }

    /**
     * BR-SC-12, BR-SC-13: the author deletes the Secret for good, in any state. A copy the reader saved stays theirs;
     * a reader who did not save it loses it too. No notification (BR-NT-4).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long me, long secretId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        secrets.delete(lockOwn(couple, secretId));
    }

    /**
     * For {@code saved}: share-locks the Secret and returns what to copy (BR-SC-11, BR-SV-1). A deletion holding the
     * row makes the save wait, then find nothing (404); a save holding it makes the deletion wait, and the copy
     * stays (SPEC §7.2). The reader's own Secret cannot be saved; the partner's PRIVATE one reads as missing; a SEALED
     * one must be opened first.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SavableCopy lockForCopy(long coupleId, long readerId, long secretId) {
        Secret secret = secrets.findByIdAndCoupleIdForShare(secretId, coupleId).orElseThrow(SecretService::notFound);
        if (secret.isWrittenBy(readerId)) {
            throw new BusinessException(ErrorCode.CANNOT_SAVE_OWN);
        }
        switch (secret.getStatus()) {
            case PRIVATE -> throw notFound(); // BR-SC-1: not visible to the reader
            case SEALED -> throw new BusinessException(ErrorCode.SECRET_NOT_OPENED);
            case OPENED -> {} // frozen (BR-SC-10), so the copy always matches
        }
        return new SavableCopy(secret.getAuthorId(), secret.getTitle(), secret.getContent(), secret.getCreatedAt());
    }

    /** BR-SV-3: which Secrets still exist (deleting is the only way one disappears). */
    @Transactional(readOnly = true)
    public Set<Long> existing(long coupleId, Collection<Long> secretIds) {
        if (secretIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(secrets.findExistingIds(coupleId, secretIds));
    }

    /** BR-SC-4: notify the reader only when the price really changes. */
    private void changePrice(Secret secret, CoupleView couple, int price, Instant now) {
        if (secret.getPrice() == price) {
            return;
        }
        secret.changePrice(price, now);
        notifications.notify(
                couple.partnerId(),
                NotificationType.SECRET_PRICE_CHANGED,
                SecretTexts.priceChanged(displayName(couple.me()), secret.getTitle(), price),
                now);
    }

    /** The Secret's row, locked; missing, or the partner's PRIVATE one, is a 404 (SPEC §7.1). */
    private Secret lockVisible(CoupleView couple, long secretId) {
        return secrets.findByIdAndCoupleIdForUpdate(secretId, couple.coupleId())
                .filter(s -> s.isVisibleTo(couple.me()))
                .orElseThrow(SecretService::notFound);
    }

    /** Same, and only the author may change it: the partner's SEALED or OPENED one is a 403. */
    private Secret lockOwn(CoupleView couple, long secretId) {
        Secret secret = lockVisible(couple, secretId);
        if (!secret.isWrittenBy(couple.me())) {
            throw new BusinessException(ErrorCode.NOT_AUTHOR);
        }
        return secret;
    }

    private static void requireNotOpened(Secret secret, Change change) {
        if (secret.isOpened()) {
            throw alreadyOpened(change);
        }
    }

    private static BusinessException alreadyOpened(Change change) {
        return new BusinessException(ErrorCode.SECRET_ALREADY_OPENED, SecretTexts.alreadyOpened(change.action));
    }

    /** One page of a list fetched with one extra row; {@code position} is the list's order column. */
    private PageResponse<SecretResponse> page(
            List<Secret> rows, CoupleView couple, Function<Secret, Instant> position) {
        List<Secret> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        Map<Long, Long> savedIds = savedItemIds(couple, page);
        List<SecretResponse> items =
                page.stream().map(s -> view(s, couple, savedIds)).toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(items);
        }
        Secret last = page.getLast();
        return PageResponse.withNext(items, Cursor.encode(position.apply(last), last.getId()));
    }

    /** Saved item ids of the caller for the partner's OPENED Secrets among these (the only ones savable). */
    private Map<Long, Long> savedItemIds(CoupleView couple, List<Secret> page) {
        List<Long> opened = page.stream()
                .filter(s -> !s.isWrittenBy(couple.me()) && s.isOpened())
                .map(Secret::getId)
                .toList();
        return saved.savedItemIds(couple.me(), SourceType.SECRET, opened);
    }

    /** The caller's view of a Secret they may see. */
    private static SecretResponse view(Secret secret, CoupleView couple, Map<Long, Long> savedIds) {
        if (secret.isWrittenBy(couple.me())) {
            return own(secret);
        }
        return switch (secret.getStatus()) {
            case SEALED -> sealed(secret);
            case OPENED -> opened(secret, savedIds.get(secret.getId()));
            case PRIVATE -> throw new IllegalStateException("The partner's PRIVATE Secret must never be shown");
        };
    }

    private static OwnSecretResponse own(Secret secret) {
        return new OwnSecretResponse(
                secret.getId(),
                true,
                secret.getTitle(),
                secret.getContent(),
                secret.getStatus(),
                secret.getPrice(),
                secret.getCreatedAt(),
                secret.getUpdatedAt(),
                secret.getSealedAt(),
                secret.getOpenedAt());
    }

    private static SealedSecretResponse sealed(Secret secret) {
        return new SealedSecretResponse(
                secret.getId(), false, SecretStatus.SEALED, secret.getTitle(), secret.getPrice(), secret.getSealedAt());
    }

    private static OpenedSecretResponse opened(Secret secret, Long savedItemId) {
        return new OpenedSecretResponse(
                secret.getId(),
                false,
                SecretStatus.OPENED,
                secret.getTitle(),
                secret.getContent(),
                secret.getPrice(),
                secret.getCreatedAt(),
                secret.getOpenedAt(),
                savedItemId);
    }

    private String displayName(long userId) {
        return users.displayNames(List.of(userId)).get(userId);
    }

    /** BR-SC-14: normalized (SPEC §6); blank means no title. */
    private static String title(String title) {
        String normalized = Texts.normalize(title);
        return Texts.isBlank(normalized) ? null : normalized;
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }

    /** A change of the author's Secret, named by the verb its refusal uses (BR-SC-10). */
    private enum Change {
        EDIT("sửa"),
        PRICE("đổi giá"),
        WITHDRAW("rút lại");

        private final String action;

        Change(String action) {
            this.action = action;
        }
    }
}
