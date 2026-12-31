package org.merra.dto;

import java.util.List;
import java.util.Map;

public record ContactImportParseResponse(
		String fileName,
		String fileType,
		List<String> sheetNames,
		String selectedSheet,
		int headerRowIndex,
		List<ImportColumnDto> columns,
		List<ImportTargetFieldDto> targetFields,
		Map<String, Integer> suggestedMappings,
		List<Map<Integer, String>> rows,
		int totalRows,
		int maxRows,
		boolean truncated
) {
	public record ImportColumnDto(
			int index,
			String header,
			List<String> sampleValues
	) {}

	public record ImportTargetFieldDto(
			String key,
			String label,
			boolean required,
			int maxLength,
			String description
	) {}
}
