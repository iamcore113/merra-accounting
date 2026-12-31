package org.merra.dto;

import java.util.List;

public record ContactImportPreviewRow(
		int rowNumber,
		String name,
		String firstName,
		String lastName,
		String emailAddress,
		String ccEmail,
		String accountNumber,
		boolean isCustomer,
		boolean isSupplier,
		String relationshipLabel,
		String taxNumber,
		String companyNumber,
		String contactStatus,
		boolean excludeFromInvoiceReminders,
		String status,
		boolean duplicate,
		List<String> duplicateFields,
		List<String> errors,
		List<String> warnings,
		boolean selectable
) {}
