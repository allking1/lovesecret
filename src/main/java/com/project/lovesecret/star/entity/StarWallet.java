package com.project.lovesecret.star.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A person's stars in one couple (SPEC 5.5, DATA-MODEL §3.8). Read-only here: the row is created and credited by
 * {@code StarWalletRepository.credit} in one atomic statement, so two gifts at once never lose a star, and stars
 * are spent on Secrets by {@code StarWalletRepository.debit} (BR-SC-7). A person who has never received a star has
 * no row, which reads as 0 stars.
 */
@Entity
@Table(name = "star_wallet")
public class StarWallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    /** Stars left to spend on Secrets (BR-SC-6). */
    @Column(nullable = false)
    private int balance;

    /** Every star received in this couple; only grows (BR-SG-3). */
    @Column(name = "total_received", nullable = false)
    private int totalReceived;

    protected StarWallet() {}

    public Long getId() {
        return id;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public long getUserId() {
        return userId;
    }

    public int getBalance() {
        return balance;
    }

    public int getTotalReceived() {
        return totalReceived;
    }
}
