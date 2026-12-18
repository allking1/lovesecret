package com.project.lovesecret.breakup.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.breakup.api.ArchiveCopy;
import com.project.lovesecret.breakup.api.EndedCoupleData;
import com.project.lovesecret.breakup.entity.Archive;
import com.project.lovesecret.breakup.entity.ArchiveItem;
import com.project.lovesecret.breakup.repository.ArchiveItemRepository;
import com.project.lovesecret.breakup.repository.ArchiveRepository;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.pairing.api.CoupleLifecycleApi;
import com.project.lovesecret.pairing.api.EndedCouple;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The ENDED scenario (SPEC BR-BR-4…8, DATA-MODEL §6): one transaction per couple, run by the job and, when a person
 * meets a couple whose PAUSED time ran out before the job did, at once ("chốt muộn", DATA-MODEL §3.1).
 *
 * <p>The transaction is {@code READ_COMMITTED}. Its first statement, the conditional {@code UPDATE} of the couple row,
 * takes that row's exclusive lock until commit. Every write and every save of the couple share-locks the same row
 * first ({@code CoupleApi.lockForWrite/lockForSaving}), so a save in flight commits before the update runs, and a
 * later one waits and then finds ENDED. Each later statement then reads the latest committed rows, so the archive
 * holds every save that succeeded (SPEC §7.2 "Lưu đúng lúc PAUSED → ENDED") even though it is read through the
 * other modules' APIs. Lock order: {@code couple}, the couple's data, {@code users} — the order of every other
 * operation.
 */
@Service
public class CoupleEndingService {

    private static final Logger log = LoggerFactory.getLogger(CoupleEndingService.class);

    private final CoupleLifecycleApi couples;
    private final List<EndedCoupleData> data;
    private final ArchiveRepository archives;
    private final ArchiveItemRepository items;
    private final NotificationApi notifications;
    private final UserApi users;
    private final TransactionTemplate endingTransaction;
    private final Clock clock;

    public CoupleEndingService(
            CoupleLifecycleApi couples,
            List<EndedCoupleData> data,
            ArchiveRepository archives,
            ArchiveItemRepository items,
            NotificationApi notifications,
            UserApi users,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.couples = couples;
        this.data = data;
        this.archives = archives;
        this.items = items;
        this.notifications = notifications;
        this.users = users;
        this.endingTransaction = new TransactionTemplate(transactionManager);
        this.endingTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.clock = clock;
    }

    /**
     * Records ENDED now for {@code userId}'s couple if its PAUSED time is over; otherwise does nothing (DATA-MODEL
     * §3.1). Outside any transaction only: the scenario must never run inside a transaction that may already hold a
     * lock it needs, since it would then wait on its own caller through a second connection.
     *
     * @throws IllegalTransactionStateException inside a transaction
     */
    public void endIfOverdue(long userId) {
        requireNoTransaction();
        Instant now = DatabaseTime.now(clock);
        couples.overdueCoupleOf(userId, now).ifPresent(coupleId -> end(coupleId, now));
    }

    /**
     * Runs the scenario for one couple in its own transaction.
     *
     * @return {@code true} when this call recorded ENDED; {@code false} when the couple was not PAUSED and over at
     *     {@code now} (ended already, restored meanwhile): nothing is written, so running twice is harmless
     *     (SPEC §7.3)
     * @throws IllegalTransactionStateException inside a transaction
     */
    public boolean end(long coupleId, Instant now) {
        requireNoTransaction();
        return Boolean.TRUE.equals(endingTransaction.execute(status -> endInTransaction(coupleId, now)));
    }

    private boolean endInTransaction(long coupleId, Instant now) {
        Optional<EndedCouple> ended = couples.markEnded(coupleId, now);
        if (ended.isEmpty()) {
            return false;
        }
        EndedCouple couple = ended.orElseThrow();
        List<Long> members = List.of(couple.user1Id(), couple.user2Id());
        Map<Long, List<ArchiveCopy>> copies = new LinkedHashMap<>();
        for (long owner : members) {
            copies.put(owner, copiesFor(coupleId, owner)); // all copies before anything is deleted
        }
        copies.forEach((owner, ownerCopies) -> archive(owner, couple, ownerCopies));
        data.forEach(module -> module.deleteCoupleData(coupleId)); // BR-BR-5
        notifyBoth(couple, now);
        log.info("Couple {} ENDED: archives created, couple data deleted", coupleId);
        return true;
    }

    /** BR-BR-4: what every module gives to {@code ownerId}'s archive. */
    private List<ArchiveCopy> copiesFor(long coupleId, long ownerId) {
        return data.stream()
                .flatMap(module -> module.archiveCopies(coupleId, ownerId).stream())
                .toList();
    }

    private void archive(long ownerId, EndedCouple couple, List<ArchiveCopy> ownerCopies) {
        Archive archive = archives.save(Archive.of(ownerId, couple));
        items.saveAll(ownerCopies.stream()
                .map(copy -> ArchiveItem.of(archive.getId(), copy))
                .toList());
    }

    /** BR-BR-8: both are told, each naming the other. */
    private void notifyBoth(EndedCouple couple, Instant now) {
        Map<Long, String> names = users.displayNames(List.of(couple.user1Id(), couple.user2Id()));
        for (long member : List.of(couple.user1Id(), couple.user2Id())) {
            String partnerName = names.get(couple.partnerOf(member));
            notifications.notify(member, NotificationType.COUPLE_ENDED, BreakupTexts.ended(partnerName), now);
        }
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException(
                    "The ENDED scenario runs in its own transaction, never inside another one");
        }
    }
}
