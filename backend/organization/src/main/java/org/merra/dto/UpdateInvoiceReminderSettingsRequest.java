package org.merra.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record UpdateInvoiceReminderSettingsRequest(
        @NotNull(message = "enabled is required.")
        Boolean enabled,
        @NotNull(message = "daysBeforeDue is required.")
        @Min(value = 0, message = "daysBeforeDue must be at least 0.")
        @Max(value = 365, message = "daysBeforeDue cannot exceed 365.")
        Integer daysBeforeDue
) {
}
