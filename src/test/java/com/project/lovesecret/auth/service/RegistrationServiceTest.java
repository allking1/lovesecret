package com.project.lovesecret.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SPEC BR-AC-2: a pair code clash (astronomically rare, so not reproducible against MySQL) is retried
 * with a new code in a new transaction; an e-mail clash is not.
 */
class RegistrationServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final Deque<String> codes = new ArrayDeque<>(List.of("AAAAAAAA", "BBBBBBBB", "CCCCCCCC", "DDDDDDDD"));
    private final PairCodeGenerator generator = new PairCodeGenerator() {
        @Override
        public String generate() {
            return codes.removeFirst();
        }
    };

    @SuppressWarnings("deprecation") // the test does not need real hashing
    private final RegistrationService service = new RegistrationService(
            users,
            new PasswordHasher(NoOpPasswordEncoder.getInstance()),
            generator,
            transactions,
            Clock.fixed(Instant.parse("2026-11-17T02:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));

    @BeforeEach
    void runCallbacksDirectly() {
        when(transactions.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> callback = call.getArgument(0);
            return callback.doInTransaction(null);
        });
    }

    @Test
    void BR_AC_2_pairCodeClash_retriesWithANewCode() {
        when(users.saveAndFlush(any(User.class)))
                .thenThrow(clash("users.uk_users_pair_code"))
                .thenAnswer(call -> withId(call.getArgument(0)));

        SignedInUser user = service.register("an@mail.com", "mat-khau-an-toan", "An");

        assertThat(user.id()).isEqualTo(1L);
        verify(users, times(2)).saveAndFlush(any(User.class));
        assertThat(codes).containsExactly("CCCCCCCC", "DDDDDDDD"); // two codes used
    }

    @Test
    void BR_AC_1_emailClash_isNotRetried() {
        when(users.saveAndFlush(any(User.class))).thenThrow(clash("users.uk_users_email"));

        assertThatThrownBy(() -> service.register("an@mail.com", "mat-khau-an-toan", "An"))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(users, times(1)).saveAndFlush(any(User.class));
    }

    @Test
    void BR_AC_2_givesUpAfterThreeClashes() {
        when(users.saveAndFlush(any(User.class))).thenThrow(clash("users.uk_users_pair_code"));

        assertThatThrownBy(() -> service.register("an@mail.com", "mat-khau-an-toan", "An"))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CONFLICT));
        verify(users, times(3)).saveAndFlush(any(User.class));
    }

    @Test
    void BR_AC_1_knownEmail_isRejectedBeforeInserting() {
        when(users.existsByEmail("an@mail.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register("  An@Mail.com ", "mat-khau-an-toan", "An"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(ErrorCode.EMAIL_TAKEN);
                    assertThat(e.field()).isEqualTo("email");
                });
    }

    private static User withId(User user) {
        ReflectionTestUtils.setField(user, "id", 1L);
        return user;
    }

    private static DataIntegrityViolationException clash(String constraint) {
        SQLException sql = new SQLException("Duplicate entry", "23000", 1062);
        return new DataIntegrityViolationException(
                "duplicate", new ConstraintViolationException("duplicate", sql, ConstraintKind.UNIQUE, constraint));
    }
}
