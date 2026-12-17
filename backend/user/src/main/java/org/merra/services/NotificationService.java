package org.merra.services;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.merra.dto.NotificationFeedResponse;
import org.merra.dto.NotificationResponse;
import org.merra.dto.UnreadNotificationCountResponse;
import org.merra.entities.Notification;
import org.merra.entities.UserAccount;
import org.merra.enums.NotificationScope;
import org.merra.enums.NotificationType;
import org.merra.multitenancy.ActiveOrganizationContextResolver;
import org.merra.repositories.NotificationRepository;
import org.merra.repositories.UserAccountRepository;
import org.merra.utilities.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityNotFoundException;

/**
 * Manages user-level and organization-level in-app notifications.
 */
@Service
public class NotificationService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationRepository notificationRepository;
    private final UserAccountRepository userAccountRepository;
    private final ActiveOrganizationContextResolver activeOrganizationContextResolver;

    public NotificationService(
            NotificationRepository notificationRepository,
            UserAccountRepository userAccountRepository) {
        this(notificationRepository, userAccountRepository, null);
    }

    @Autowired
    public NotificationService(
            NotificationRepository notificationRepository,
            UserAccountRepository userAccountRepository,
            @Autowired(required = false) ActiveOrganizationContextResolver activeOrganizationContextResolver) {
        this.notificationRepository = notificationRepository;
        this.userAccountRepository = userAccountRepository;
        this.activeOrganizationContextResolver = activeOrganizationContextResolver;
    }

    /**
     * Creates the one-time welcome notification when a user finishes setting up their account,
     * even if they do not yet belong to any organization.
     */
    @Transactional
    public Optional<NotificationResponse> notifyUserAccountSetupCompletedOnce(UserAccount user) {
        if (user == null || user.getUserId() == null) {
            return Optional.empty();
        }
        String displayName = resolveUserDisplayName(user);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("userId", user.getUserId().toString());
        metadata.put("email", user.getEmail());

        return createNotification(
                NotificationScope.USER,
                user,
                null,
                NotificationType.ACCOUNT_SETUP_COMPLETED,
                "Welcome to MERRA, " + displayName + "!",
                "Your account setup is complete. You can now create an organization or accept an invitation to collaborate.",
                "ACCOUNT_SETUP:" + user.getUserId(),
                metadata
        );
    }

    /**
     * Creates the one-time organization notification immediately after an organization is created.
     */
    @Transactional
    public Optional<NotificationResponse> notifyOrganizationCreatedOnce(UUID organizationId, String organizationDisplayName) {
        if (organizationId == null) {
            return Optional.empty();
        }
        String safeName = (organizationDisplayName != null && !organizationDisplayName.isBlank())
                ? organizationDisplayName.trim()
                : "your organization";

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("organizationId", organizationId.toString());
        metadata.put("organizationName", safeName);

        return createNotification(
                NotificationScope.ORGANIZATION,
                null,
                organizationId,
                NotificationType.ORGANIZATION_CREATED,
                "Organization Created",
                "Welcome! \"" + safeName + "\" has been created and initialized.",
                "ORG_CREATED:" + organizationId,
                metadata
        );
    }

    /**
     * Emits a user-level notification when an existing user account is invited to join an organization.
     */
    @Transactional
    public Optional<NotificationResponse> notifyUserInvitation(
            UserAccount invitee,
            UUID organizationId,
            String organizationDisplayName,
            String role,
            UUID invitationId) {
        if (invitee == null || invitee.getUserId() == null || organizationId == null) {
            return Optional.empty();
        }
        String safeOrgName = (organizationDisplayName != null && !organizationDisplayName.isBlank())
                ? organizationDisplayName.trim()
                : "an organization";
        String safeRole = (role != null && !role.isBlank()) ? role.trim() : "MEMBER";

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("organizationId", organizationId.toString());
        metadata.put("organizationName", safeOrgName);
        metadata.put("role", safeRole);
        if (invitationId != null) {
            metadata.put("invitationId", invitationId.toString());
        }

        String dedupKey = invitationId != null ? "ORG_INVITATION:" + invitationId : null;
        return createNotification(
                NotificationScope.USER,
                invitee,
                organizationId,
                NotificationType.ORGANIZATION_INVITATION,
                "Organization Invitation",
                "You have been invited to join \"" + safeOrgName + "\" as " + safeRole
                        + ". Please check your email (" + invitee.getEmail() + ") for the invitation details.",
                dedupKey,
                metadata
        );
    }

    /**
     * Emits a user-level notification when a user is removed from an organization.
     */
    @Transactional
    public Optional<NotificationResponse> notifyUserRemovedFromOrganization(
            UserAccount user,
            UUID organizationId,
            String organizationDisplayName) {
        if (user == null || user.getUserId() == null) {
            return Optional.empty();
        }
        String safeOrgName = (organizationDisplayName != null && !organizationDisplayName.isBlank())
                ? organizationDisplayName.trim()
                : "the organization";

        Map<String, Object> metadata = new LinkedHashMap<>();
        if (organizationId != null) {
            metadata.put("organizationId", organizationId.toString());
        }
        metadata.put("organizationName", safeOrgName);

        return createNotification(
                NotificationScope.USER,
                user,
                organizationId,
                NotificationType.ORGANIZATION_MEMBER_REMOVED,
                "Removed from Organization",
                "You have been removed from \"" + safeOrgName + "\". Check your email for more details.",
                null,
                metadata
        );
    }

    /**
     * Emits a user-level notification when a user's membership role is updated.
     */
    @Transactional
    public Optional<NotificationResponse> notifyUserRoleChanged(
            UserAccount user,
            UUID organizationId,
            String organizationDisplayName,
            String oldRole,
            String newRole) {
        if (user == null || user.getUserId() == null) {
            return Optional.empty();
        }
        String safeOrgName = (organizationDisplayName != null && !organizationDisplayName.isBlank())
                ? organizationDisplayName.trim()
                : "the organization";

        Map<String, Object> metadata = new LinkedHashMap<>();
        if (organizationId != null) {
            metadata.put("organizationId", organizationId.toString());
        }
        metadata.put("organizationName", safeOrgName);
        metadata.put("oldRole", oldRole);
        metadata.put("newRole", newRole);

        return createNotification(
                NotificationScope.USER,
                user,
                organizationId,
                NotificationType.ORGANIZATION_ROLE_CHANGED,
                "Membership Role Updated",
                "Your role in \"" + safeOrgName + "\" has changed from " + oldRole + " to " + newRole + ".",
                null,
                metadata
        );
    }

    /**
     * Generic idempotent notification creator used by lifecycle hooks and scheduled jobs.
     */
    @Transactional
    public Optional<NotificationResponse> createNotification(
            NotificationScope scope,
            UserAccount recipientUser,
            UUID organizationId,
            NotificationType type,
            String title,
            String message,
            String deduplicationKey,
            Map<String, Object> metadata) {
        if (scope == null || type == null || title == null || message == null) {
            throw new IllegalArgumentException("Notification scope, type, title, and message are required.");
        }
        if (scope == NotificationScope.USER && (recipientUser == null || recipientUser.getUserId() == null)) {
            throw new IllegalArgumentException("User-scoped notification requires a recipient user.");
        }
        if (scope == NotificationScope.ORGANIZATION && organizationId == null) {
            throw new IllegalArgumentException("Organization-scoped notification requires an organizationId.");
        }

        if (deduplicationKey != null && !deduplicationKey.isBlank()) {
            if (notificationRepository.existsByDeduplicationKey(deduplicationKey)) {
                return Optional.empty();
            }
        } else {
            deduplicationKey = null;
        }

        Notification notification = new Notification();
        notification.setScope(scope);
        notification.setRecipientUser(scope == NotificationScope.USER ? recipientUser : null);
        notification.setOrganizationId(organizationId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setDeduplicationKey(deduplicationKey);
        notification.setMetadata(metadata);

        try {
            Notification saved = notificationRepository.save(notification);
            return Optional.of(toResponse(saved));
        } catch (DataIntegrityViolationException ex) {
            if (deduplicationKey != null) {
                logger.debug("Duplicate notification skipped for deduplicationKey '{}'", deduplicationKey);
                return Optional.empty();
            }
            throw ex;
        }
    }

    /**
     * Lists notifications visible to the authenticated user.
     * Supports filtering by scope ({@code ALL}, {@code USER}, {@code ORGANIZATION}) and {@code unreadOnly}.
     */
    @Transactional(readOnly = true)
    public NotificationFeedResponse getNotifications(
            String scopeFilter,
            boolean unreadOnly,
            int page,
            int size,
            UUID requestedOrgId) {
        UserAccount currentUser = getCurrentUser();
        UUID userId = currentUser.getUserId();
        UUID activeOrgId = resolveAuthorizedOrgId(userId, requestedOrgId);

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize);

        String normalizedScope = scopeFilter != null ? scopeFilter.trim().toUpperCase() : "ALL";
        Page<Notification> results;

        if ("USER".equals(normalizedScope)) {
            results = notificationRepository.findUserNotifications(NotificationScope.USER, userId, unreadOnly, pageable);
        } else if ("ORGANIZATION".equals(normalizedScope)) {
            if (activeOrgId == null) {
                return new NotificationFeedResponse(List.of(), countUnread(userId, null), 0, safePage, safeSize);
            }
            results = notificationRepository.findOrganizationNotifications(
                    NotificationScope.ORGANIZATION, activeOrgId, unreadOnly, pageable);
        } else {
            if (activeOrgId != null) {
                results = notificationRepository.findCombinedNotifications(userId, activeOrgId, unreadOnly, pageable);
            } else {
                results = notificationRepository.findUserNotifications(NotificationScope.USER, userId, unreadOnly, pageable);
            }
        }

        List<NotificationResponse> items = results.getContent().stream().map(this::toResponse).toList();
        long unreadCount = countUnread(userId, activeOrgId);
        return new NotificationFeedResponse(items, unreadCount, results.getTotalElements(), safePage, safeSize);
    }

    @Transactional(readOnly = true)
    public UnreadNotificationCountResponse getUnreadCount(UUID requestedOrgId) {
        UserAccount currentUser = getCurrentUser();
        UUID userId = currentUser.getUserId();
        UUID activeOrgId = resolveAuthorizedOrgId(userId, requestedOrgId);
        return new UnreadNotificationCountResponse(countUnread(userId, activeOrgId));
    }

    @Transactional
    public NotificationResponse markAsRead(UUID notificationId) {
        if (notificationId == null) {
            throw new IllegalArgumentException("Notification ID cannot be null.");
        }
        UserAccount currentUser = getCurrentUser();
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new EntityNotFoundException("Notification not found: " + notificationId));

        verifyNotificationAccess(notification, currentUser.getUserId());

        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(OffsetDateTime.now());
            notification = notificationRepository.save(notification);
        }
        return toResponse(notification);
    }

    @Transactional
    public int markAllAsRead(String scopeFilter, UUID requestedOrgId) {
        UserAccount currentUser = getCurrentUser();
        UUID userId = currentUser.getUserId();
        UUID activeOrgId = resolveAuthorizedOrgId(userId, requestedOrgId);
        OffsetDateTime now = OffsetDateTime.now();

        String normalizedScope = scopeFilter != null ? scopeFilter.trim().toUpperCase() : "ALL";
        int updated = 0;

        if (!"ORGANIZATION".equals(normalizedScope)) {
            updated += notificationRepository.markAllUserNotificationsRead(userId, now);
        }
        if (!"USER".equals(normalizedScope) && activeOrgId != null) {
            updated += notificationRepository.markAllOrganizationNotificationsRead(activeOrgId, now);
        }
        return updated;
    }

    @Transactional
    public void dismissNotification(UUID notificationId) {
        if (notificationId == null) {
            throw new IllegalArgumentException("Notification ID cannot be null.");
        }
        UserAccount currentUser = getCurrentUser();
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new EntityNotFoundException("Notification not found: " + notificationId));

        verifyNotificationAccess(notification, currentUser.getUserId());

        if (!notification.isDismissed()) {
            notification.setDismissed(true);
            if (!notification.isRead()) {
                notification.setRead(true);
                notification.setReadAt(OffsetDateTime.now());
            }
            notificationRepository.save(notification);
        }
    }

    private void verifyNotificationAccess(Notification notification, UUID currentUserId) {
        if (notification.getScope() == NotificationScope.USER) {
            UUID ownerId = notification.getRecipientUser() != null ? notification.getRecipientUser().getUserId() : null;
            if (!currentUserId.equals(ownerId)) {
                throw new AccessDeniedException("You do not have access to this notification.");
            }
            return;
        }
        if (notification.getScope() == NotificationScope.ORGANIZATION) {
            UUID orgId = notification.getOrganizationId();
            boolean isMember = orgId != null
                    && activeOrganizationContextResolver != null
                    && activeOrganizationContextResolver.isActiveMember(currentUserId, orgId);
            if (!isMember) {
                throw new AccessDeniedException("You do not have access to this organization notification.");
            }
        }
    }

    private UUID resolveAuthorizedOrgId(UUID userId, UUID requestedOrgId) {
        if (activeOrganizationContextResolver == null) {
            return null;
        }
        return activeOrganizationContextResolver.resolveActiveOrganizationId(userId, requestedOrgId).orElse(null);
    }

    private long countUnread(UUID userId, UUID activeOrgId) {
        return activeOrgId != null
                ? notificationRepository.countUnreadCombinedNotifications(userId, activeOrgId)
                : notificationRepository.countUnreadUserNotifications(userId);
    }

    private UserAccount getCurrentUser() {
        return SecurityUtils.getPrincipal(UserAccount.class)
                .or(() -> userAccountRepository.findAuthenticatedUser())
                .orElseThrow(() -> new EntityNotFoundException("Authenticated user not found."));
    }

    private NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(
                n.getId(),
                n.getScope(),
                n.getType(),
                n.getTitle(),
                n.getMessage(),
                n.getOrganizationId(),
                n.getMetadata() != null ? n.getMetadata() : Map.of(),
                n.isRead(),
                n.getReadAt(),
                n.getCreatedAt()
        );
    }

    private String resolveUserDisplayName(UserAccount user) {
        String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
        String last = user.getLastName() != null ? user.getLastName().trim() : "";
        String full = (first + " " + last).trim();
        return !full.isBlank() ? full : user.getEmail();
    }
}
