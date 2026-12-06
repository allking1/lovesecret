package com.project.lovesecret.secret.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A Secret (SPEC 4.4, 5.6): PRIVATE → SEALED (priced) → OPENED (the partner paid), SEALED → PRIVATE when
 * withdrawn. Each transition checks the state it starts from, so a bug cannot skip a step; the service checks the
 * caller and the state first and answers the user. The price exists exactly while SEALED or OPENED, and so does
 * {@code sealedAt} (also CHECKed by the table, DATA-MODEL §3.11).
 */
@Entity
@Table(name = "secret")
public class Secret {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(name = "author_id", nullable = false)
    private long authorId;

    /** {@code null} when the Secret has no title (BR-SC-14). */
    @Column(length = 100)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SecretStatus status;

    /** Stars to open it while SEALED, the stars paid once OPENED; {@code null} while PRIVATE (BR-SC-5). */
    private Integer price;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** When the current price was first set: the partner's list order. {@code null} while PRIVATE. */
    @Column(name = "sealed_at")
    private Instant sealedAt;

    @Column(name = "opened_at")
    private Instant openedAt;

    protected Secret() {}

    private Secret(long coupleId, long authorId, String title, String content, Instant now) {
        this.coupleId = coupleId;
        this.authorId = authorId;
        this.title = title;
        this.content = content;
        this.status = SecretStatus.PRIVATE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * BR-SC-1: a new Secret, PRIVATE. Texts already normalized (SPEC §6).
     *
     * @param title {@code null} for none (BR-SC-14)
     */
    public static Secret write(long coupleId, long authorId, String title, String content, Instant now) {
        return new Secret(coupleId, authorId, title, content, now);
    }

    public boolean isWrittenBy(long userId) {
        return authorId == userId;
    }

    /** BR-SC-1: the author sees it in any state; the partner only once it has a price (SEALED or OPENED). */
    public boolean isVisibleTo(long userId) {
        return isWrittenBy(userId) || status != SecretStatus.PRIVATE;
    }

    public boolean isOpened() {
        return status == SecretStatus.OPENED;
    }

    /** BR-SC-3, BR-SC-14: new title and content while not OPENED; the price is untouched (BR-SC-8). */
    public void rewrite(String newTitle, String newContent, Instant at) {
        require(status != SecretStatus.OPENED, "An OPENED Secret cannot change");
        this.title = newTitle;
        this.content = newContent;
        this.updatedAt = at;
    }

    /** BR-SC-2: PRIVATE → SEALED; the partner now sees it, first in their list. */
    public void seal(int newPrice, Instant at) {
        require(status == SecretStatus.PRIVATE, "Only a PRIVATE Secret can be sealed");
        this.status = SecretStatus.SEALED;
        this.price = newPrice;
        this.sealedAt = at;
        this.updatedAt = at;
    }

    /** BR-SC-4: a new price while SEALED; its place in the partner's list stays. */
    public void changePrice(int newPrice, Instant at) {
        require(status == SecretStatus.SEALED, "Only a SEALED Secret can change its price");
        this.price = newPrice;
        this.updatedAt = at;
    }

    /** BR-SC-5: SEALED → PRIVATE; the price is cleared, sealing again needs a new one. */
    public void withdraw(Instant at) {
        require(status == SecretStatus.SEALED, "Only a SEALED Secret can be withdrawn");
        this.status = SecretStatus.PRIVATE;
        this.price = null;
        this.sealedAt = null;
        this.updatedAt = at;
    }

    /** BR-SC-7: SEALED → OPENED; the price stays as the stars paid. The author did not change it. */
    public void open(Instant at) {
        require(status == SecretStatus.SEALED, "Only a SEALED Secret can be opened");
        this.status = SecretStatus.OPENED;
        this.openedAt = at;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    public Long getId() {
        return id;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public long getAuthorId() {
        return authorId;
    }

    /** {@code null} when the Secret has no title. */
    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public SecretStatus getStatus() {
        return status;
    }

    /** {@code null} while PRIVATE. */
    public Integer getPrice() {
        return price;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** {@code null} while PRIVATE. */
    public Instant getSealedAt() {
        return sealedAt;
    }

    /** {@code null} until OPENED. */
    public Instant getOpenedAt() {
        return openedAt;
    }
}
