package org.merra.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record ContactDetailResponse(
        UUID contactId,
        String name,
        String firstName,
        String lastName,
        String emailAddress,
        String ccEmail,
        String accountNumber,
        Boolean isSupplier,
        Boolean isCustomer,
        String taxNumber,
        String companyNumber,
        String contactStatus,
        Boolean isTenant,
        UUID counterPartyId,
        String counterPartyName,
        String counterpartyKey,
        Boolean excludeFromInvoiceReminders,
        PaymentTermsDto paymentTerms,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public ContactDetailResponse {
        isSupplier = Boolean.TRUE.equals(isSupplier);
        isCustomer = Boolean.TRUE.equals(isCustomer);
        isTenant = Boolean.TRUE.equals(isTenant);
        excludeFromInvoiceReminders = Boolean.TRUE.equals(excludeFromInvoiceReminders);
        contactStatus = (contactStatus != null && !contactStatus.isBlank()) ? contactStatus : "ACTIVE";
    }
}
