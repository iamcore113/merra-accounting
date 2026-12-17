package org.merra.controller;

import java.util.Map;
import java.util.UUID;

import org.merra.api.ApiResponse;
import org.merra.dto.NotificationFeedResponse;
import org.merra.dto.NotificationResponse;
import org.merra.dto.UnreadNotificationCountResponse;
import org.merra.services.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for user-level and organization-level notifications.
 * Accessible to any authenticated user (including {@code ROLE_IDLE} users with no organization).
 */
@RestController
@RequestMapping("api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<NotificationFeedResponse>> getNotifications(
            @RequestParam(name = "scope", defaultValue = "ALL") String scope,
            @RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestHeader(name = "X-Organization-Id", required = false) String organizationIdHeader,
            @RequestHeader(name = "X-Tenant-Id", required = false) String tenantIdHeader) {
        UUID requestedOrgId = parseOrgHeader(organizationIdHeader, tenantIdHeader);
        NotificationFeedResponse feed = notificationService.getNotifications(
                scope, unreadOnly, page, size, requestedOrgId);
        return ResponseEntity.ok(new ApiResponse<>(
                "Notifications retrieved successfully.",
                true,
                HttpStatus.OK,
                feed));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<UnreadNotificationCountResponse>> getUnreadCount(
            @RequestHeader(name = "X-Organization-Id", required = false) String organizationIdHeader,
            @RequestHeader(name = "X-Tenant-Id", required = false) String tenantIdHeader) {
        UUID requestedOrgId = parseOrgHeader(organizationIdHeader, tenantIdHeader);
        UnreadNotificationCountResponse count = notificationService.getUnreadCount(requestedOrgId);
        return ResponseEntity.ok(new ApiResponse<>(
                "Unread notification count retrieved successfully.",
                true,
                HttpStatus.OK,
                count));
    }

    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markAsRead(
            @PathVariable("notificationId") UUID notificationId) {
        NotificationResponse updated = notificationService.markAsRead(notificationId);
        return ResponseEntity.ok(new ApiResponse<>(
                "Notification marked as read.",
                true,
                HttpStatus.OK,
                updated));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> markAllAsRead(
            @RequestParam(name = "scope", defaultValue = "ALL") String scope,
            @RequestHeader(name = "X-Organization-Id", required = false) String organizationIdHeader,
            @RequestHeader(name = "X-Tenant-Id", required = false) String tenantIdHeader) {
        UUID requestedOrgId = parseOrgHeader(organizationIdHeader, tenantIdHeader);
        int updatedCount = notificationService.markAllAsRead(scope, requestedOrgId);
        return ResponseEntity.ok(new ApiResponse<>(
                "Notifications marked as read.",
                true,
                HttpStatus.OK,
                Map.of("updatedCount", updatedCount)));
    }

    @DeleteMapping("/{notificationId}")
    public ResponseEntity<ApiResponse<Void>> dismissNotification(
            @PathVariable("notificationId") UUID notificationId) {
        notificationService.dismissNotification(notificationId);
        return ResponseEntity.ok(new ApiResponse<>(
                "Notification dismissed.",
                true,
                HttpStatus.OK,
                null));
    }

    private UUID parseOrgHeader(String organizationIdHeader, String tenantIdHeader) {
        String raw = (organizationIdHeader != null && !organizationIdHeader.isBlank())
                ? organizationIdHeader
                : tenantIdHeader;
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
