package org.merra.services;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.merra.dto.ContactImportField;
import org.merra.dto.ContactImportParseResponse;
import org.merra.dto.ContactImportParseResponse.ImportColumnDto;
import org.merra.dto.ContactImportParseResponse.ImportTargetFieldDto;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class SpreadsheetContactParser {

	public static final int MAX_IMPORT_ROWS = 1000;
	public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
	private static final int SAMPLE_VALUE_LIMIT = 3;

	public ContactImportParseResponse parse(MultipartFile file, String requestedSheetName, Integer requestedHeaderRow) {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("Please upload a non-empty spreadsheet or CSV file.");
		}
		if (file.getSize() > MAX_FILE_SIZE_BYTES) {
			throw new IllegalArgumentException("File exceeds the maximum allowed size of 5 MB.");
		}

		String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "contacts";
		String fileType = resolveFileType(fileName);
		int headerRowIndex = (requestedHeaderRow != null && requestedHeaderRow >= 1) ? requestedHeaderRow : 1;

		try (InputStream is = file.getInputStream()) {
			if ("CSV".equals(fileType)) {
				return parseCsv(is, fileName, headerRowIndex);
			}
			return parseExcel(is, fileName, fileType, requestedSheetName, headerRowIndex);
		} catch (IllegalArgumentException e) {
			throw e;
		} catch (IOException e) {
			throw new IllegalArgumentException("Unable to read uploaded file. Please ensure it is a valid Excel or CSV file.", e);
		} catch (Exception e) {
			throw new IllegalArgumentException("Failed to parse spreadsheet: " + e.getMessage(), e);
		}
	}

	private String resolveFileType(String fileName) {
		String lower = fileName.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".xlsx")) {
			return "XLSX";
		}
		if (lower.endsWith(".xls")) {
			return "XLS";
		}
		if (lower.endsWith(".csv")) {
			return "CSV";
		}
		throw new IllegalArgumentException("Unsupported file format. Please upload an .xlsx, .xls, or .csv file.");
	}

	private ContactImportParseResponse parseExcel(
			InputStream inputStream,
			String fileName,
			String fileType,
			String requestedSheetName,
			int headerRowIndex) throws IOException {
		try (Workbook workbook = WorkbookFactory.create(inputStream)) {
			int sheetCount = workbook.getNumberOfSheets();
			if (sheetCount == 0) {
				throw new IllegalArgumentException("The uploaded workbook contains no sheets.");
			}

			List<String> sheetNames = new ArrayList<>();
			for (int i = 0; i < sheetCount; i++) {
				sheetNames.add(workbook.getSheetName(i));
			}

			Sheet sheet;
			if (requestedSheetName != null && !requestedSheetName.isBlank()) {
				sheet = workbook.getSheet(requestedSheetName);
				if (sheet == null) {
					throw new IllegalArgumentException("Sheet '" + requestedSheetName + "' was not found in the workbook.");
				}
			} else {
				sheet = workbook.getSheetAt(0);
			}

			String selectedSheet = sheet.getSheetName();
			int headerZeroBased = headerRowIndex - 1;
			Row headerRow = sheet.getRow(headerZeroBased);
			if (headerRow == null || headerRow.getLastCellNum() <= 0) {
				throw new IllegalArgumentException("Header row " + headerRowIndex + " is empty in sheet '" + selectedSheet + "'.");
			}

			DataFormatter formatter = new DataFormatter(Locale.US);
			FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

			int lastCol = Math.max(0, headerRow.getLastCellNum());
			List<String> rawHeaders = new ArrayList<>();
			for (int c = 0; c < lastCol; c++) {
				rawHeaders.add(readCellAsString(headerRow.getCell(c), formatter, evaluator));
			}
			List<String> headers = disambiguateHeaders(rawHeaders);

			List<Map<Integer, String>> dataRows = new ArrayList<>();
			int totalRows = 0;
			int lastRowNum = sheet.getLastRowNum();
			for (int r = headerZeroBased + 1; r <= lastRowNum; r++) {
				Row row = sheet.getRow(r);
				if (row == null) {
					continue;
				}
				Map<Integer, String> rowMap = new LinkedHashMap<>();
				boolean hasContent = false;
				int colsToRead = Math.max(headers.size(), Math.max(0, row.getLastCellNum()));
				for (int c = 0; c < Math.min(colsToRead, headers.size()); c++) {
					String val = readCellAsString(row.getCell(c), formatter, evaluator);
					if (!val.isEmpty()) {
						hasContent = true;
					}
					rowMap.put(c, val);
				}
				if (!hasContent) {
					continue;
				}
				totalRows++;
				if (dataRows.size() < MAX_IMPORT_ROWS) {
					dataRows.add(rowMap);
				}
			}

			boolean truncated = totalRows > MAX_IMPORT_ROWS;
			return buildParseResponse(fileName, fileType, sheetNames, selectedSheet, headerRowIndex, headers, dataRows, totalRows, truncated);
		}
	}

	private ContactImportParseResponse parseCsv(InputStream inputStream, String fileName, int headerRowIndex) throws IOException {
		String content = readUtf8WithoutBom(inputStream);
		CSVFormat format = CSVFormat.RFC4180.builder()
				.setIgnoreEmptyLines(true)
				.setTrim(true)
				.get();

		List<List<String>> allRecords = new ArrayList<>();
		try (CSVParser parser = CSVParser.parse(content, format)) {
			for (CSVRecord record : parser) {
				List<String> values = new ArrayList<>();
				boolean hasContent = false;
				for (int i = 0; i < record.size(); i++) {
					String val = record.get(i) != null ? record.get(i).trim() : "";
					if (!val.isEmpty()) {
						hasContent = true;
					}
					values.add(val);
				}
				if (hasContent) {
					allRecords.add(values);
				}
			}
		}

		if (allRecords.size() < headerRowIndex) {
			throw new IllegalArgumentException("Header row " + headerRowIndex + " does not exist in the uploaded CSV file.");
		}

		List<String> headers = disambiguateHeaders(allRecords.get(headerRowIndex - 1));
		List<Map<Integer, String>> dataRows = new ArrayList<>();
		int totalRows = 0;
		for (int i = headerRowIndex; i < allRecords.size(); i++) {
			List<String> record = allRecords.get(i);
			Map<Integer, String> rowMap = new LinkedHashMap<>();
			boolean hasContent = false;
			for (int c = 0; c < headers.size(); c++) {
				String val = c < record.size() ? record.get(c).trim() : "";
				if (!val.isEmpty()) {
					hasContent = true;
				}
				rowMap.put(c, val);
			}
			if (!hasContent) {
				continue;
			}
			totalRows++;
			if (dataRows.size() < MAX_IMPORT_ROWS) {
				dataRows.add(rowMap);
			}
		}

		boolean truncated = totalRows > MAX_IMPORT_ROWS;
		return buildParseResponse(
				fileName,
				"CSV",
				List.of("CSV"),
				"CSV",
				headerRowIndex,
				headers,
				dataRows,
				totalRows,
				truncated);
	}

	private ContactImportParseResponse buildParseResponse(
			String fileName,
			String fileType,
			List<String> sheetNames,
			String selectedSheet,
			int headerRowIndex,
			List<String> headers,
			List<Map<Integer, String>> dataRows,
			int totalRows,
			boolean truncated) {
		List<ImportColumnDto> columns = new ArrayList<>();
		for (int c = 0; c < headers.size(); c++) {
			List<String> samples = new ArrayList<>();
			for (Map<Integer, String> row : dataRows) {
				String val = row.get(c);
				if (val != null && !val.isBlank()) {
					samples.add(val);
					if (samples.size() >= SAMPLE_VALUE_LIMIT) {
						break;
					}
				}
			}
			columns.add(new ImportColumnDto(c, headers.get(c), samples));
		}

		List<ImportTargetFieldDto> targetFields = Arrays.stream(ContactImportField.values())
				.map(f -> new ImportTargetFieldDto(
						f.getKey(),
						f.getLabel(),
						f.isRequired(),
						f.getMaxLength(),
						f.getDescription()))
				.toList();

		Map<String, Integer> suggestedMappings = suggestMappings(headers);

		return new ContactImportParseResponse(
				fileName,
				fileType,
				sheetNames,
				selectedSheet,
				headerRowIndex,
				columns,
				targetFields,
				suggestedMappings,
				dataRows,
				totalRows,
				MAX_IMPORT_ROWS,
				truncated);
	}

	public Map<String, Integer> suggestMappings(List<String> headers) {
		Map<String, Integer> result = new LinkedHashMap<>();
		Set<Integer> usedColumns = new HashSet<>();

		List<String> normalizedHeaders = headers.stream()
				.map(SpreadsheetContactParser::normalizeHeader)
				.toList();

		// Pass 1: exact match against field key or alias
		for (ContactImportField field : ContactImportField.values()) {
			String normalizedKey = normalizeHeader(field.getKey());
			for (int i = 0; i < normalizedHeaders.size(); i++) {
				if (usedColumns.contains(i)) {
					continue;
				}
				String h = normalizedHeaders.get(i);
				if (h.isEmpty()) {
					continue;
				}
				if (h.equals(normalizedKey) || field.getAliases().contains(h)) {
					result.put(field.getKey(), i);
					usedColumns.add(i);
					break;
				}
			}
		}

		// Pass 2: loose contains match for unmapped fields
		for (ContactImportField field : ContactImportField.values()) {
			if (result.containsKey(field.getKey())) {
				continue;
			}
			for (int i = 0; i < normalizedHeaders.size(); i++) {
				if (usedColumns.contains(i)) {
					continue;
				}
				String h = normalizedHeaders.get(i);
				if (h.isEmpty()) {
					continue;
				}
				boolean matched = field.getAliases().stream()
						.filter(alias -> alias.length() >= 4)
						.anyMatch(h::contains);
				if (matched) {
					result.put(field.getKey(), i);
					usedColumns.add(i);
					break;
				}
			}
		}

		return result;
	}

	public byte[] generateTemplateWorkbook() {
		try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet = workbook.createSheet("Contacts");

			String[] headers = {
					"Contact Name",
					"First Name",
					"Last Name",
					"Email Address",
					"CC Email",
					"Account Number",
					"Contact Type",
					"Tax Number",
					"Company Number"
			};

			CellStyle headerStyle = workbook.createCellStyle();
			Font headerFont = workbook.createFont();
			headerFont.setBold(true);
			headerFont.setColor(IndexedColors.WHITE.getIndex());
			headerStyle.setFont(headerFont);
			headerStyle.setFillForegroundColor(IndexedColors.DARK_GREEN.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
			headerStyle.setBorderBottom(BorderStyle.THIN);

			Row headerRow = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = headerRow.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(headerStyle);
			}

			String[][] samples = {
					{
							"Acme Corporation", "Jane", "Doe", "jane@acme.com", "billing@acme.com",
							"1001", "customer", "US123456789", "REG-9001"
					},
					{
							"Northwind Supplies Ltd", "Mark", "Smith", "accounts@northwind.com", "",
							"2001", "supplier", "GB987654321", "NW-4421"
					},
					{
							"Global Partners Inc", "Alex", "Rivera", "alex@globalpartners.com", "ap@globalpartners.com",
							"3001", "both", "US555444333", "GP-7788"
					}
			};

			for (int r = 0; r < samples.length; r++) {
				Row row = sheet.createRow(r + 1);
				for (int c = 0; c < samples[r].length; c++) {
					row.createCell(c).setCellValue(samples[r][c]);
				}
			}

			for (int i = 0; i < headers.length; i++) {
				sheet.autoSizeColumn(i);
				sheet.setColumnWidth(i, Math.max(sheet.getColumnWidth(i) + 1024, 4200));
			}

			workbook.write(out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException("Failed to generate contact import template", e);
		}
	}

	private String readCellAsString(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
		if (cell == null) {
			return "";
		}
		try {
			String formatted = formatter.formatCellValue(cell, evaluator);
			return formatted != null ? formatted.trim() : "";
		} catch (Exception e) {
			// Fall back to raw cached formatting if a formula cannot be evaluated
			String formatted = formatter.formatCellValue(cell);
			return formatted != null ? formatted.trim() : "";
		}
	}

	private List<String> disambiguateHeaders(List<String> rawHeaders) {
		List<String> result = new ArrayList<>();
		Map<String, Integer> seen = new HashMap<>();
		for (int i = 0; i < rawHeaders.size(); i++) {
			String raw = rawHeaders.get(i) != null ? rawHeaders.get(i).trim() : "";
			String base = raw.isEmpty() ? "Column " + (i + 1) : raw;
			String key = base.toLowerCase(Locale.ROOT);
			int count = seen.getOrDefault(key, 0) + 1;
			seen.put(key, count);
			result.add(count == 1 ? base : base + " (" + count + ")");
		}
		return result;
	}

	private String readUtf8WithoutBom(InputStream inputStream) throws IOException {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
			StringBuilder sb = new StringBuilder();
			char[] buffer = new char[4096];
			int read;
			while ((read = reader.read(buffer)) != -1) {
				sb.append(buffer, 0, read);
			}
			if (!sb.isEmpty() && sb.charAt(0) == '\uFEFF') {
				return sb.substring(1);
			}
			return sb.toString();
		}
	}

	static String normalizeHeader(String value) {
		if (value == null) {
			return "";
		}
		return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}
}
