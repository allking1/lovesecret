package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.PairCodeProperties;
import com.project.lovesecret.auth.dto.PairCodeResponse;
import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.DatabaseConstraints;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.quota.DailyQuota;
import com.project.lovesecret.common.quota.QuotaKey;
import com.project.lovesecret.common.quota.QuotaType;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The caller's own pair code (SPEC BR-PC-2, BR-PC-3).
 *
 * <p>Like {@link RegistrationService}, {@link #regenerate} is <b>not</b> {@code @Transactional}: a new code
 * that clashes with {@code uk_users_pair_code} marks the transaction rollback-only, so each attempt
 * runs in a fresh one. The daily count is consumed <i>inside</i> that transaction, because BR-PC-3
 * counts successful changes only: a clash rolls the count back with the code (the opposite of
 * BR-PR-6, where failures must be counted).
 */
@Service
public class PairCodeService {

    /** A clash needs two equal codes out of 31^8; three in a row means something else is wrong. */
    static final int MAX_ATTEMPTS = 3;

    static final String PAIR_CODE_CONSTRAINT = "uk_users_pair_code";

    private final UserRepository users;
    private final PairCodeGenerator generator;
    private final DailyQuota quota;
    private final PairCodeProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PairCodeService(
            UserRepository users,
            PairCodeGenerator generator,
            DailyQuota quota,
            PairCodeProperties properties,
            TransactionTemplate transactions,
            Clock clock) {
        this.users = users;
        this.generator = generator;
        this.quota = quota;
        this.properties = properties;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PairCodeResponse current(long userId) {
        User user = users.findById(userId).orElseThrow(PairCodeService::notFound);
        int remaining = quota.remaining(todaysKey(userId), properties.codeChangeDailyLimit());
        return new PairCodeResponse(user.getPairCode(), remaining);
    }

    /** BR-PC-2: a new random code, the old one stops working at once. BR-PC-3: limited per day. */
    public PairCodeResponse regenerate(long userId) {
        QuotaKey key = todaysKey(userId);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String code = generator.generate();
            try {
                return transactions.execute(status -> changeCode(userId, key, code));
            } catch (DataIntegrityViolationException clash) {
                if (!DatabaseConstraints.violates(clash, PAIR_CODE_CONSTRAINT)) {
                    throw clash;
                }
            }
        }
        throw new BusinessException(ErrorCode.CONFLICT);
    }

    /**
     * Row lock first: the user row is also written by logins, renames and the pairing slice, and a
     * request being sent with the old code locks this row too, so the two queue up (SPEC §7.2).
     */
    private PairCodeResponse changeCode(long userId, QuotaKey key, String code) {
        User user = users.findByIdForUpdate(userId).orElseThrow(PairCodeService::notFound);
        int limit = properties.codeChangeDailyLimit();
        if (!quota.tryConsume(key, 1, limit)) {
            throw new BusinessException(ErrorCode.PAIR_CODE_CHANGE_DAILY_LIMIT);
        }
        user.changePairCode(code);
        users.flush(); // surface a uk_users_pair_code clash here, inside the retry loop
        return new PairCodeResponse(code, quota.remaining(key, limit));
    }

    /** BR-PC-3 counts per calendar day in Asia/Ho_Chi_Minh (the clock's zone). */
    private QuotaKey todaysKey(long userId) {
        return new QuotaKey(userId, QuotaType.PAIR_CODE_CHANGE, LocalDate.now(clock));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
