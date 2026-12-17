package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.pairing.repository.PairRequestParties;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Who is told what when a pair request changes (BR-NT-3), in one place for the sender, the service and the expiry
 * job. Every method runs inside the caller's transaction ({@code NotificationApi.notify} is {@code MANDATORY}) and
 * is called only for requests whose conditional update that transaction won, so a notification exists exactly when
 * its change committed, and a job run twice never repeats one (SPEC §7.3).
 *
 * <p>Since slice 9 a notification row has no foreign key to {@code users} (V16), so inserting one takes no lock on
 * the person notified and cannot reverse the pairing lock order ({@code users}, then {@code pair_request}).
 */
@Component
public class PairingNotifications {

    private final NotificationApi notifications;
    private final UserApi users;

    public PairingNotifications(NotificationApi notifications, UserApi users) {
        this.notifications = notifications;
        this.users = users;
    }

    /** A new request: told to its receiver. */
    void received(long receiverId, String senderName, Instant now) {
        notify(receiverId, NotificationType.PAIR_REQUEST_RECEIVED, PairingTexts.received(senderName), now);
    }

    /** BR-PR-10: told to the sender of the accepted request. */
    void accepted(long senderId, long receiverId, Instant now) {
        String receiverName = names(List.of(receiverId)).get(receiverId);
        notify(senderId, NotificationType.PAIR_REQUEST_ACCEPTED, PairingTexts.accepted(receiverName), now);
    }

    /** BR-PR-9 and each request of "decline all" (BR-PR-3): told to each sender. */
    void declined(List<PairRequestParties> declined, Instant now) {
        Map<Long, String> names = names(receivers(declined));
        for (PairRequestParties request : declined) {
            notify(
                    request.senderId(),
                    NotificationType.PAIR_REQUEST_DECLINED,
                    PairingTexts.declined(names.get(request.receiverId())),
                    now);
        }
    }

    /** BR-PR-8: told to the sender when the expiry job records EXPIRED. */
    void expired(PairRequestParties request, Instant now) {
        String receiverName = names(List.of(request.receiverId())).get(request.receiverId());
        notify(request.senderId(), NotificationType.PAIR_REQUEST_EXPIRED, PairingTexts.expired(receiverName), now);
    }

    /**
     * BR-PR-10: requests cancelled because {@code pairedA} and {@code pairedB} just paired. Only third-party senders
     * are told (decision of 17/12/2026): the two who paired caused the cancellation themselves.
     */
    void cancelledByPairing(List<PairRequestParties> cancelled, long pairedA, long pairedB, Instant now) {
        List<PairRequestParties> toTell = cancelled.stream()
                .filter(r -> r.senderId() != pairedA && r.senderId() != pairedB)
                .toList();
        Map<Long, String> names = names(receivers(toTell));
        for (PairRequestParties request : toTell) {
            notify(
                    request.senderId(),
                    NotificationType.PAIR_REQUEST_CANCELLED,
                    PairingTexts.cancelled(names.get(request.receiverId())),
                    now);
        }
    }

    private void notify(long userId, NotificationType type, String content, Instant now) {
        notifications.notify(userId, type, content, now);
    }

    private Map<Long, String> names(Collection<Long> userIds) {
        return userIds.isEmpty() ? Map.of() : users.displayNames(userIds);
    }

    private static List<Long> receivers(List<PairRequestParties> requests) {
        return requests.stream().map(PairRequestParties::receiverId).distinct().toList();
    }
}
