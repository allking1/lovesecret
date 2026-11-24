package com.project.lovesecret.auth.repository;

import com.project.lovesecret.auth.entity.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    /** {@code SELECT … FOR UPDATE}: use as the first read of a transaction that changes the user. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    /** {@code SELECT … FOR UPDATE}: use as the first read of a transaction that changes the user. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") long id);

    /** Read on every authenticated request to drop sessions of an older password (BR-AC-4). */
    @Query("select u.credentialsVersion from User u where u.id = :id")
    Optional<Integer> findCredentialsVersion(@Param("id") long id);

    /** Atomic bump, used when a stolen remember-me token is detected: ends every session at once. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.credentialsVersion = u.credentialsVersion + 1 where u.id = :id")
    int incrementCredentialsVersion(@Param("id") long id);
}
