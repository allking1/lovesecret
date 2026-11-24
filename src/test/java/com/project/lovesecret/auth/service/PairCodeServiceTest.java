package com.project.lovesecret.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.project.lovesecret.auth.PairCodeProperties;
import com.project.lovesecret.auth.dto.PairCodeResponse;
import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.quota.DailyQuota;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SPEC BR-PC-2: a new code that clashes with another user's (astronomically rare, so not reproducible
 * on MySQL) is retried with another code in a fresh transaction.
 */
class PairCodeServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final DailyQuota quota = mock(DailyQuota.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final Deque<String> codes = new ArrayDeque<>(List.of("AAAAAAAA", "BBBBBBBB", "CCCCCCCC", "DDDDDDDD"));
    private final User user = User.register("an@mail.com", "{noop}x", "An", "OLDCODE2", Instant.EPOCH);

    private final PairCodeService service = new PairCodeService(
            users,
            new PairCodeGenerator() {
                @Override
                public String generate() {
                    return codes.removeFirst();
                }
            },
            quota,
            new PairCodeProperties(5),
            transactions,
            Clock.fixed(Instant.parse("2026-11-17T02:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));

    @BeforeEach
    void setUp() {
        when(transactions.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> callback = call.getArgument(0);
            return callback.doInTransaction(null);
        });
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(quota.tryConsume(any(), anyInt(), anyInt())).thenReturn(true);
        when(quota.remaining(any(), anyInt())).thenReturn(4);
    }

    @Test
    void BR_PC_2_regenerateCollision_retriesWithAnotherCode() {
        doThrow(clash("users.uk_users_pair_code")).doNothing().when(users).flush();

        PairCodeResponse response = service.regenerate(1);

        assertThat(response.pairCode()).isEqualTo("BBBBBBBB");
        assertThat(user.getPairCode()).isEqualTo("BBBBBBBB");
        assertThat(codes).containsExactly("CCCCCCCC", "DDDDDDDD");
    }

    @Test
    void BR_PC_2_givesUpAfterThreeCollisions() {
        doThrow(clash("users.uk_users_pair_code")).when(users).flush();

        assertThatThrownBy(() -> service.regenerate(1))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test
    void BR_PC_3_noQuotaLeft_isRejectedWithoutChangingTheCode() {
        doNothing().when(users).flush();
        when(quota.tryConsume(any(), anyInt(), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> service.regenerate(1))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PAIR_CODE_CHANGE_DAILY_LIMIT));
        assertThat(user.getPairCode()).isEqualTo("OLDCODE2");
    }

    private static DataIntegrityViolationException clash(String constraint) {
        SQLException sql = new SQLException("Duplicate entry", "23000", 1062);
        return new DataIntegrityViolationException(
                "duplicate", new ConstraintViolationException("duplicate", sql, ConstraintKind.UNIQUE, constraint));
    }
}
