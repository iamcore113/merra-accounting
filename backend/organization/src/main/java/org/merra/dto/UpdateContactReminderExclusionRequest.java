package org.merra.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateContactReminderExclusionRequest(
        @NotNull(message = "excluded flag is required.")
        Boolean excluded
) {
}
