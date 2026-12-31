package org.merra.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

public record InvoiceImportCommitRequest(
		@NotEmpty @Valid List<InvoiceImportRowCandidate> rows,
		String defaultInvoiceType,
		String defaultStatus,
		String defaultLineAmountType,
		String defaultAccountCode,
		InvoiceImportDuplicateStrategy duplicateStrategy) {
	public InvoiceImportCommitRequest {
		if (duplicateStrategy == null) {
			duplicateStrategy = InvoiceImportDuplicateStrategy.SKIP;
		}
	}
}
