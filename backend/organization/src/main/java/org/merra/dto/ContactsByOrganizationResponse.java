package org.merra.dto;

import java.util.UUID;

public record ContactsByOrganizationResponse(
		String organizationName,
		UUID contactId,
		String contactName,
		String accountNumber,
		String emailAddress,
		String ccEmail,
		Boolean isSupplier,
		Boolean isCustomer,
		String status,
		Boolean isTenant,
		UUID counterPartyId,
		String counterPartyName,
		String counterpartyKey,
		Boolean excludeFromInvoiceReminders,
		PaymentTermsDto paymentTerms
) {
	public ContactsByOrganizationResponse {
		organizationName = organizationName != null ? organizationName : "";
		contactName = contactName != null ? contactName : "";
		isSupplier = Boolean.TRUE.equals(isSupplier);
		isCustomer = Boolean.TRUE.equals(isCustomer);
		isTenant = Boolean.TRUE.equals(isTenant);
		excludeFromInvoiceReminders = Boolean.TRUE.equals(excludeFromInvoiceReminders);
		status = (status != null && !status.isBlank()) ? status : "ACTIVE";
	}
}
