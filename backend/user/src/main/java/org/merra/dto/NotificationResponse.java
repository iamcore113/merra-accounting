package org.merra.dto;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.merra.enums.NotificationScope;
import org.merra.enums.NotificationType;

public record NotificationResponse(
        UUID id,
        NotificationScope scope,
        NotificationType type,
        String title,
        String message,
        UUID organizationId,
        Map<String, Object> metadata,
        boolean read,
        OffsetDateTime readAt,
        OffsetDateTime createdAt
) {
}
