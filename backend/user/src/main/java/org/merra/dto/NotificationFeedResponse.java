package org.merra.dto;

import java.util.List;

public record NotificationFeedResponse(
        List<NotificationResponse> notifications,
        long unreadCount,
        long totalElements,
        int page,
        int size
) {
}
