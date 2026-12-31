package org.merra.repositories;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.merra.entities.Notification;
import org.merra.enums.NotificationScope;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    boolean existsByDeduplicationKey(String deduplicationKey);

    @Query("""
            SELECT n FROM Notification n
            WHERE n.isDismissed = false
              AND n.scope = :scope
              AND n.recipientUser.userId = :userId
              AND (:unreadOnly = false OR n.isRead = false)
            ORDER BY n.createdAt DESC
            """)
    Page<Notification> findUserNotifications(
            @Param("scope") NotificationScope scope,
            @Param("userId") UUID userId,
            @Param("unreadOnly") boolean unreadOnly,
            Pageable pageable);

    @Query("""
            SELECT n FROM Notification n
            WHERE n.isDismissed = false
              AND n.scope = :scope
              AND n.organizationId = :organizationId
              AND (:unreadOnly = false OR n.isRead = false)
            ORDER BY n.createdAt DESC
            """)
    Page<Notification> findOrganizationNotifications(
            @Param("scope") NotificationScope scope,
            @Param("organizationId") UUID organizationId,
            @Param("unreadOnly") boolean unreadOnly,
            Pageable pageable);

    @Query("""
            SELECT n FROM Notification n
            WHERE n.isDismissed = false
              AND (:unreadOnly = false OR n.isRead = false)
              AND (
                  (n.scope = org.merra.enums.NotificationScope.USER AND n.recipientUser.userId = :userId)
                  OR
                  (n.scope = org.merra.enums.NotificationScope.ORGANIZATION AND n.organizationId = :organizationId)
              )
            ORDER BY n.createdAt DESC
            """)
    Page<Notification> findCombinedNotifications(
            @Param("userId") UUID userId,
            @Param("organizationId") UUID organizationId,
            @Param("unreadOnly") boolean unreadOnly,
            Pageable pageable);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE n.isDismissed = false
              AND n.isRead = false
              AND n.scope = org.merra.enums.NotificationScope.USER
              AND n.recipientUser.userId = :userId
            """)
    long countUnreadUserNotifications(@Param("userId") UUID userId);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE n.isDismissed = false
              AND n.isRead = false
              AND (
                  (n.scope = org.merra.enums.NotificationScope.USER AND n.recipientUser.userId = :userId)
                  OR
                  (n.scope = org.merra.enums.NotificationScope.ORGANIZATION AND n.organizationId = :organizationId)
              )
            """)
    long countUnreadCombinedNotifications(
            @Param("userId") UUID userId,
            @Param("organizationId") UUID organizationId);

    @Modifying
    @Query("""
            UPDATE Notification n
            SET n.isRead = true, n.readAt = :readAt
            WHERE n.isDismissed = false
              AND n.isRead = false
              AND n.scope = org.merra.enums.NotificationScope.USER
              AND n.recipientUser.userId = :userId
            """)
    int markAllUserNotificationsRead(
            @Param("userId") UUID userId,
            @Param("readAt") OffsetDateTime readAt);

    @Modifying
    @Query("""
            UPDATE Notification n
            SET n.isRead = true, n.readAt = :readAt
            WHERE n.isDismissed = false
              AND n.isRead = false
              AND n.scope = org.merra.enums.NotificationScope.ORGANIZATION
              AND n.organizationId = :organizationId
            """)
    int markAllOrganizationNotificationsRead(
            @Param("organizationId") UUID organizationId,
            @Param("readAt") OffsetDateTime readAt);
}
