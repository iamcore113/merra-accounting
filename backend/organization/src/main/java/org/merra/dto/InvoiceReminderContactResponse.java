package org.merra.dto;

import java.util.UUID;

public record InvoiceReminderContactResponse(
        UUID contactId,
        String name,
        String emailAddress,
        String accountNumber,
        String contactStatus,
        boolean isTenant,
        UUID counterPartyId,
        String counterPartyName,
        boolean excludeFromInvoiceReminders
) {
}
