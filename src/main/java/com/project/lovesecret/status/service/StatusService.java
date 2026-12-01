package com.project.lovesecret.status.service;

import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Texts;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.status.StatusProperties;
import com.project.lovesecret.status.dto.StatusBoardResponse;
import com.project.lovesecret.status.dto.StatusResponse;
import com.project.lovesecret.status.entity.Status;
import com.project.lovesecret.status.repository.StatusRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Status (SPEC 5.4). Each write is one transaction around "lock the couple, check ACTIVE, write"
 * ({@link CoupleApi#lockForWrite}), so it either lands before a breakup or is refused (SPEC §7.2).
 */
@Service
public class StatusService {

    private final CoupleApi couples;
    private final StatusRepository statuses;
    private final StatusProperties properties;
    private final Clock clock;

    public StatusService(CoupleApi couples, StatusRepository statuses, StatusProperties properties, Clock clock) {
        this.couples = couples;
        this.statuses = statuses;
        this.properties = properties;
        this.clock = clock;
    }

    /** Both Statuses still shown (BR-ST-2); readable while ACTIVE or PAUSED. */
    @Transactional(readOnly = true)
    public StatusBoardResponse board(long userId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(userId, now);
        List<Status> visible = statuses.findVisible(couple.coupleId(), Status.visibilityCutoff(now, properties.ttl()));
        return new StatusBoardResponse(find(visible, couple.me()), find(visible, couple.partnerId()), now);
    }

    /** BR-ST-1/2/3: replaces the caller's Status and restarts its 24h. */
    @Transactional
    public StatusResponse set(long userId, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(userId, now);
        String normalized = Texts.normalize(content);
        statuses.upsert(userId, couple.coupleId(), normalized, now);
        return new StatusResponse(normalized, now, now.plus(properties.ttl()));
    }

    /** BR-ST-2: deletes the caller's Status; nothing to delete is fine too. */
    @Transactional
    public void clear(long userId) {
        Instant now = DatabaseTime.now(clock);
        couples.lockForWrite(userId, now); // BR-BR-2: refused while PAUSED, even with nothing to delete
        statuses.deleteOwn(userId);
    }

    private StatusResponse find(List<Status> visible, long userId) {
        return visible.stream()
                .filter(s -> s.getUserId() == userId)
                .findFirst()
                .map(s -> new StatusResponse(s.getContent(), s.getSetAt(), s.expiresAt(properties.ttl())))
                .orElse(null);
    }
}
