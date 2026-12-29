package org.merra.dto;

public record InvoiceImportRowCandidate(
		int rowNumber,
		String invoiceType,
		String invoiceNumber,
		String contact,
		String issueDate,
		String dueDate,
		String status,
		String lineAmountType,
		String description,
		String quantity,
		String unitAmount,
		String accountCode,
		String taxType,
		String discountRate,
		String reference,
		String note) {
}
