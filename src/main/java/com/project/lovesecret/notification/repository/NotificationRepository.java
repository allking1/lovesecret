package com.project.lovesecret.notification.repository;

import com.project.lovesecret.notification.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

/** Notifications. Slice 6 only inserts; the list and unread-count queries come with slice 9. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {}
