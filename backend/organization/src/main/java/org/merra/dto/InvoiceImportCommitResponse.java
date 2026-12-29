package org.merra.dto;

import java.util.List;

public record InvoiceImportCommitResponse(
		int importedCount,
		int skippedCount,
		int failedCount,
		List<InvoiceImportRowResult> results) {
	public record InvoiceImportRowResult(
			int rowNumber,
			String invoiceNumber,
			String invoiceType,
			String contact,
			String outcome,
			String message) {
	}
}
