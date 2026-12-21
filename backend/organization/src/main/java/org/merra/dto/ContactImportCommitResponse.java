package org.merra.dto;

import java.util.List;
import java.util.UUID;

public record ContactImportCommitResponse(
		int importedCount,
		int skippedCount,
		int failedCount,
		List<ContactImportRowResult> results
) {
	public record ContactImportRowResult(
			int rowNumber,
			String name,
			String accountNumber,
			String outcome,
			UUID contactId,
			String message
	) {}
}
