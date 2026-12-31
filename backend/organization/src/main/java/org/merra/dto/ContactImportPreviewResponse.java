package org.merra.dto;

import java.util.List;

public record ContactImportPreviewResponse(
		List<ContactImportPreviewRow> rows,
		int totalRows,
		int readyCount,
		int warningCount,
		int duplicateCount,
		int errorCount
) {}
