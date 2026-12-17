package org.merra.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record BulkUpdateContactReminderExclusionsRequest(
        @NotNull(message = "excludedContactIds cannot be null.")
        List<UUID> excludedContactIds
) {
}
