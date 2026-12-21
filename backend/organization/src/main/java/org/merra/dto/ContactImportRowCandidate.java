package org.merra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ContactImportRowCandidate(
		int rowNumber,
		String name,
		String firstName,
		String lastName,
		String emailAddress,
		String ccEmail,
		String accountNumber,
		String relationship,
		String isCustomer,
		String isSupplier,
		String taxNumber,
		String companyNumber,
		String contactStatus,
		String excludeFromInvoiceReminders
) {}
