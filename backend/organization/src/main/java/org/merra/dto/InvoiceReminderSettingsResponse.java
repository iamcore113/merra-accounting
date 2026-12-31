package org.merra.dto;

import java.util.UUID;

public record InvoiceReminderSettingsResponse(
        UUID organizationId,
        boolean enabled,
        int daysBeforeDue,
        long excludedCustomerCount,
        long totalCustomerCount
) {
}
