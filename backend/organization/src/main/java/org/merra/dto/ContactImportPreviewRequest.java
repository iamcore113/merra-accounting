package org.merra.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotEmpty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ContactImportPreviewRequest(
		@NotEmpty(message = "At least one row is required")
		List<ContactImportRowCandidate> rows,
		Boolean defaultIsCustomer,
		Boolean defaultIsSupplier,
		String defaultContactStatus,
		ContactImportDuplicateStrategy duplicateStrategy
) {
	public ContactImportPreviewRequest {
		defaultIsCustomer = defaultIsCustomer != null ? defaultIsCustomer : Boolean.TRUE;
		defaultIsSupplier = defaultIsSupplier != null ? defaultIsSupplier : Boolean.FALSE;
		defaultContactStatus = (defaultContactStatus != null && !defaultContactStatus.isBlank())
				? defaultContactStatus.trim().toUpperCase()
				: "ACTIVE";
		duplicateStrategy = duplicateStrategy != null ? duplicateStrategy : ContactImportDuplicateStrategy.SKIP;
	}
}
