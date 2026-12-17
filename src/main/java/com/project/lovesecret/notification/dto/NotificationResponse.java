package com.project.lovesecret.notification.dto;

import com.project.lovesecret.notification.api.NotificationType;
import java.time.Instant;

/**
 * One notification as its owner sees it (BR-NT-1, BR-NT-4): the kind and the sentence written when it happened,
 * nothing pointing at the source data. The page chooses where a click leads from {@code type} alone.
 */
public record NotificationResponse(long id, NotificationType type, String content, Instant createdAt, boolean read) {}
