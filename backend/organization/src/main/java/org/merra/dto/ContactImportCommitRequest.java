package org.merra.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotEmpty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ContactImportCommitRequest(
		@NotEmpty(message = "At least one contact row must be selected for import")
		List<ContactImportRowCandidate> rows,
		Boolean defaultIsCustomer,
		Boolean defaultIsSupplier,
		String defaultContactStatus,
		ContactImportDuplicateStrategy duplicateStrategy
) {
	public ContactImportCommitRequest {
		defaultIsCustomer = defaultIsCustomer != null ? defaultIsCustomer : Boolean.TRUE;
		defaultIsSupplier = defaultIsSupplier != null ? defaultIsSupplier : Boolean.FALSE;
		defaultContactStatus = (defaultContactStatus != null && !defaultContactStatus.isBlank())
				? defaultContactStatus.trim().toUpperCase()
				: "ACTIVE";
		duplicateStrategy = duplicateStrategy != null ? duplicateStrategy : ContactImportDuplicateStrategy.SKIP;
	}
}
