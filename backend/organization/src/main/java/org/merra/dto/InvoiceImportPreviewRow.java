package org.merra.dto;

import java.util.List;

public record InvoiceImportPreviewRow(
		int rowNumber,
		String invoiceType,
		String invoiceNumber,
		String contact,
		String resolvedContactName,
		String issueDate,
		String dueDate,
		String status,
		String lineAmountType,
		String description,
		Double quantity,
		Double unitAmount,
		String accountCode,
		String taxType,
		Integer discountRate,
		String reference,
		String note,
		String rowStatus,
		boolean duplicate,
		List<String> duplicateFields,
		List<String> errors,
		List<String> warnings) {
}
