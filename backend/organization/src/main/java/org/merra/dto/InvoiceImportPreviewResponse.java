package org.merra.dto;

import java.util.List;

public record InvoiceImportPreviewResponse(
		int totalRows,
		int readyCount,
		int warningCount,
		int duplicateCount,
		int errorCount,
		List<InvoiceImportPreviewRow> rows) {
}
