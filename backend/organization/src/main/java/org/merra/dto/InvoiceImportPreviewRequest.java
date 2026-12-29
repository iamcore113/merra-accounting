package org.merra.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record InvoiceImportPreviewRequest(
		@NotNull @Valid List<InvoiceImportRowCandidate> rows,
		String defaultInvoiceType,
		String defaultStatus,
		String defaultLineAmountType,
		String defaultAccountCode,
		InvoiceImportDuplicateStrategy duplicateStrategy) {
	public InvoiceImportPreviewRequest {
		if (duplicateStrategy == null) {
			duplicateStrategy = InvoiceImportDuplicateStrategy.SKIP;
		}
	}
}
