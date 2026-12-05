package com.project.lovesecret.star.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.quota.DailyQuota;
import com.project.lovesecret.common.quota.QuotaKey;
import com.project.lovesecret.common.quota.QuotaType;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Texts;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.star.StarProperties;
import com.project.lovesecret.star.dto.GiveStarsRequest;
import com.project.lovesecret.star.dto.StarGiftDirection;
import com.project.lovesecret.star.dto.StarGiftResponse;
import com.project.lovesecret.star.dto.StarWalletResponse;
import com.project.lovesecret.star.entity.StarGift;
import com.project.lovesecret.star.entity.StarWallet;
import com.project.lovesecret.star.repository.StarGiftRepository;
import com.project.lovesecret.star.repository.StarWalletRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Star gifting (SPEC 5.5). Giving is a write, so only while the couple is ACTIVE; the wallet and the history can
 * be read while ACTIVE or PAUSED (BR-BR-2, through {@link CoupleApi}). Each person sees only their own wallet and
 * the gifts they gave or received (BR-SG-7).
 */
@Service
public class StarGiftService {

    private final CoupleApi couples;
    private final UserApi users;
    private final NotificationApi notifications;
    private final DailyQuota quota;
    private final StarWalletRepository wallets;
    private final StarGiftRepository gifts;
    private final StarProperties properties;
    private final LimitsProperties limits;
    private final Clock clock;

    public StarGiftService(
            CoupleApi couples,
            UserApi users,
            NotificationApi notifications,
            DailyQuota quota,
            StarWalletRepository wallets,
            StarGiftRepository gifts,
            StarProperties properties,
            LimitsProperties limits,
            Clock clock) {
        this.couples = couples;
        this.users = users;
        this.notifications = notifications;
        this.quota = quota;
        this.wallets = wallets;
        this.gifts = gifts;
        this.properties = properties;
        this.limits = limits;
        this.clock = clock;
    }

    /**
     * BR-SG-1, -2, -3, -6 in one transaction: counting the stars against today's limit, crediting the partner's
     * wallet, recording the gift and notifying the partner either all happen or none does. So a refused or failed
     * gift is never counted towards the 10 stars (unlike BR-PR-6, where failures must count).
     *
     * <p>Lock order: couple row (shared, BR-BR-2) → the giver's {@code daily_quota} row (exclusive; two gifts by
     * the same person queue here, so they cannot pass the limit together, SPEC §7.2) → the receiver's wallet row
     * (exclusive, via the upsert) → the gift insert (shared locks on the parent rows through its foreign keys).
     * A→B and B→A at the same time use different quota rows and different wallet rows, so they never wait on each
     * other.
     *
     * <p>READ_COMMITTED: {@link CoupleApi} reads {@code users} before any lock. Under REPEATABLE READ that read
     * would fix the snapshot, and the "how many are left" read after a refused {@code UPDATE} could show a count
     * older than the row this transaction has just locked, giving a wrong number in the message.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StarGiftResponse give(long me, GiveStarsRequest request) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        int amount = request.amount();
        QuotaKey key = todaysKey(me, now);
        int dailyLimit = properties.dailyLimit();
        if (!quota.tryConsume(key, amount, dailyLimit)) {
            throw dailyLimitRefusal(quota.remaining(key, dailyLimit), dailyLimit);
        }
        wallets.credit(couple.coupleId(), couple.partnerId(), amount);
        String message = Texts.normalize(request.message());
        StarGift gift = gifts.save(StarGift.give(couple.coupleId(), me, couple.partnerId(), amount, message, now));
        String giverName = users.displayNames(List.of(me)).get(me);
        notifications.notify(
                couple.partnerId(),
                NotificationType.STAR_GIFT_RECEIVED,
                StarGiftTexts.received(giverName, amount, message),
                now);
        return view(gift, me);
    }

    /** BR-SG-7: the caller's own wallet and how many stars they can still give today. */
    @Transactional(readOnly = true)
    public StarWalletResponse wallet(long me) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Optional<StarWallet> wallet = wallets.findByCoupleIdAndUserId(couple.coupleId(), me);
        int dailyLimit = properties.dailyLimit();
        return new StarWalletResponse(
                wallet.map(StarWallet::getBalance).orElse(0),
                wallet.map(StarWallet::getTotalReceived).orElse(0),
                quota.remaining(todaysKey(me, now), dailyLimit),
                dailyLimit);
    }

    /** BR-SG-5 (received) and BR-SG-7 (given): newest first, cursor-paged, in the current couple only. */
    @Transactional(readOnly = true)
    public PageResponse<StarGiftResponse> list(long me, StarGiftDirection direction, String cursor) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterCreatedAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        Limit limit = Limit.of(limits.pageSize() + 1); // one extra row tells whether another page exists
        List<StarGift> rows = direction == StarGiftDirection.RECEIVED
                ? gifts.findReceived(couple.coupleId(), me, afterCreatedAt, afterId, limit)
                : gifts.findGiven(couple.coupleId(), me, afterCreatedAt, afterId, limit);
        List<StarGift> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        List<StarGiftResponse> items = page.stream().map(g -> view(g, me)).toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(items);
        }
        StarGift last = page.getLast();
        return PageResponse.withNext(items, Cursor.encode(last.getCreatedAt(), last.getId()));
    }

    /** One gift the caller gave or received; anything else reads as missing (SPEC §7.1). */
    @Transactional(readOnly = true)
    public StarGiftResponse get(long me, long giftId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        StarGift gift = gifts.findVisible(giftId, couple.coupleId(), me)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return view(gift, me);
    }

    /** BR-SG-2: the message says how many are left, so the person knows what to choose instead. */
    private static BusinessException dailyLimitRefusal(int remaining, int dailyLimit) {
        String message =
                remaining == 0 ? StarGiftTexts.dailyLimitReached(dailyLimit) : StarGiftTexts.onlyRemaining(remaining);
        return new BusinessException(ErrorCode.STAR_DAILY_LIMIT, message);
    }

    /** BR-SG-2 counts per calendar day in Asia/Ho_Chi_Minh (the clock's zone). */
    private QuotaKey todaysKey(long me, Instant now) {
        return new QuotaKey(me, QuotaType.STAR_GIFT, LocalDate.ofInstant(now, clock.getZone()));
    }

    private static StarGiftResponse view(StarGift gift, long me) {
        StarGiftDirection direction = gift.isGivenBy(me) ? StarGiftDirection.GIVEN : StarGiftDirection.RECEIVED;
        return new StarGiftResponse(gift.getId(), direction, gift.getAmount(), gift.getMessage(), gift.getCreatedAt());
    }
}
