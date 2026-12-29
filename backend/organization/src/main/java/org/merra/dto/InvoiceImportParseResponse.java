package org.merra.dto;

import java.util.List;
import java.util.Map;

import org.merra.dto.ContactImportParseResponse.ImportColumnDto;
import org.merra.dto.ContactImportParseResponse.ImportTargetFieldDto;

public record InvoiceImportParseResponse(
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
		boolean truncated) {
}
