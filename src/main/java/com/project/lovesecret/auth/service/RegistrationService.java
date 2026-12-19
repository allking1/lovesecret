package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.DatabaseConstraints;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Emails;
import com.project.lovesecret.common.validation.Texts;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates accounts (SPEC BR-AC-1, BR-AC-2).
 *
 * <p>Deliberately <b>not</b> {@code @Transactional}: each insert attempt runs in its own transaction
 * through {@link TransactionTemplate}. When the database rejects a duplicate, Hibernate marks the
 * transaction rollback-only, so retrying inside it would still fail at commit. A pair-code clash is
 * retried with a fresh code in a fresh transaction; an e-mail clash propagates and
 * {@code GlobalExceptionHandler} turns it into {@code 409 EMAIL_TAKEN} (DATA-MODEL §3.16).
 */
@Service
public class RegistrationService {

    static final int MAX_ATTEMPTS = 3;
    static final String PAIR_CODE_CONSTRAINT = "uk_users_pair_code";

    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final PairCodeGenerator pairCodes;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public RegistrationService(
            UserRepository users,
            PasswordHasher passwordHasher,
            PairCodeGenerator pairCodes,
            TransactionTemplate transactions,
            Clock clock) {
        this.users = users;
        this.passwordHasher = passwordHasher;
        this.pairCodes = pairCodes;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Inputs are validated by the request DTO; they are normalized here before storing. */
    public SignedInUser register(String rawEmail, String rawPassword, String rawDisplayName) {
        String email = Emails.normalize(rawEmail);
        // Early, friendly answer for the common case. Not a guarantee: two simultaneous registrations
        // can both pass it, and then uk_users_email decides.
        if (users.existsByEmail(email)) {
            throw BusinessException.onField(ErrorCode.EMAIL_TAKEN, "email");
        }
        String passwordHash = passwordHasher.hash(rawPassword); // slow BCrypt, outside any transaction
        String displayName = Texts.normalize(rawDisplayName);
        Instant now = DatabaseTime.now(clock);

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String pairCode = pairCodes.generate();
            try {
                User user = transactions.execute(
                        status -> users.saveAndFlush(User.register(email, passwordHash, displayName, pairCode, now)));
                return SignedInUser.of(user);
            } catch (DataIntegrityViolationException clash) {
                if (!DatabaseConstraints.violates(clash, PAIR_CODE_CONSTRAINT)) {
                    throw clash;
                }
            }
        }
        throw new BusinessException(ErrorCode.CONFLICT);
    }
}
