package org.merra.services;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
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
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.merra.dto.ContactImportParseResponse.ImportColumnDto;
import org.merra.dto.ContactImportParseResponse.ImportTargetFieldDto;
import org.merra.dto.InvoiceImportField;
import org.merra.dto.InvoiceImportParseResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class SpreadsheetInvoiceParser {

	public static final int MAX_IMPORT_ROWS = 1000;
	public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
	private static final int SAMPLE_VALUE_LIMIT = 3;

	public InvoiceImportParseResponse parse(MultipartFile file, String requestedSheetName, Integer requestedHeaderRow) {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("Please upload a non-empty spreadsheet or CSV file.");
		}
		if (file.getSize() > MAX_FILE_SIZE_BYTES) {
			throw new IllegalArgumentException("File exceeds the maximum allowed size of 5 MB.");
		}

		String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "invoices";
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

	private InvoiceImportParseResponse parseExcel(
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

			int maxColumns = headerRow.getLastCellNum();
			List<String> headers = new ArrayList<>(maxColumns);
			for (int c = 0; c < maxColumns; c++) {
				String headerVal = readCellValue(headerRow.getCell(c), formatter, evaluator);
				headers.add(headerVal.isEmpty() ? "Column " + (c + 1) : headerVal);
			}

			List<Map<Integer, String>> dataRows = new ArrayList<>();
			int lastRowNum = sheet.getLastRowNum();
			int totalNonEmptyRows = 0;
			boolean truncated = false;

			for (int r = headerZeroBased + 1; r <= lastRowNum; r++) {
				Row row = sheet.getRow(r);
				if (row == null) {
					continue;
				}
				Map<Integer, String> rowMap = new LinkedHashMap<>();
				boolean hasContent = false;
				for (int c = 0; c < maxColumns; c++) {
					String val = readCellValue(row.getCell(c), formatter, evaluator);
					if (!val.isEmpty()) {
						hasContent = true;
					}
					rowMap.put(c, val);
				}
				if (!hasContent) {
					continue;
				}
				totalNonEmptyRows++;
				if (dataRows.size() < MAX_IMPORT_ROWS) {
					dataRows.add(rowMap);
				} else {
					truncated = true;
				}
			}

			return buildResponse(fileName, fileType, sheetNames, selectedSheet, headerRowIndex, headers, dataRows, totalNonEmptyRows, truncated);
		}
	}

	private InvoiceImportParseResponse parseCsv(InputStream inputStream, String fileName, int headerRowIndex) throws IOException {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
				CSVParser parser = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).setTrim(true).build().parse(reader)) {
			List<CSVRecord> records = parser.getRecords();
			if (records.isEmpty() || records.size() < headerRowIndex) {
				throw new IllegalArgumentException("Header row " + headerRowIndex + " does not exist in CSV file.");
			}

			CSVRecord headerRecord = records.get(headerRowIndex - 1);
			int maxColumns = headerRecord.size();
			if (maxColumns == 0) {
				throw new IllegalArgumentException("Header row " + headerRowIndex + " is empty in CSV file.");
			}

			List<String> headers = new ArrayList<>(maxColumns);
			for (int c = 0; c < maxColumns; c++) {
				String raw = cleanCell(headerRecord.get(c));
				if (c == 0 && raw.startsWith("\uFEFF")) {
					raw = raw.substring(1).trim();
				}
				headers.add(raw.isEmpty() ? "Column " + (c + 1) : raw);
			}

			List<Map<Integer, String>> dataRows = new ArrayList<>();
			int totalNonEmptyRows = 0;
			boolean truncated = false;

			for (int r = headerRowIndex; r < records.size(); r++) {
				CSVRecord record = records.get(r);
				Map<Integer, String> rowMap = new LinkedHashMap<>();
				boolean hasContent = false;
				for (int c = 0; c < maxColumns; c++) {
					String val = c < record.size() ? cleanCell(record.get(c)) : "";
					if (!val.isEmpty()) {
						hasContent = true;
					}
					rowMap.put(c, val);
				}
				if (!hasContent) {
					continue;
				}
				totalNonEmptyRows++;
				if (dataRows.size() < MAX_IMPORT_ROWS) {
					dataRows.add(rowMap);
				} else {
					truncated = true;
				}
			}

			return buildResponse(fileName, "CSV", List.of("CSV"), "CSV", headerRowIndex, headers, dataRows, totalNonEmptyRows, truncated);
		}
	}

	private InvoiceImportParseResponse buildResponse(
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

		List<ImportTargetFieldDto> targetFields = Arrays.stream(InvoiceImportField.values())
				.map(f -> new ImportTargetFieldDto(
						f.getKey(),
						f.getLabel(),
						f.isRequired(),
						f.getMaxLength(),
						f.getDescription()))
				.toList();

		Map<String, Integer> suggestedMappings = suggestMappings(headers);

		return new InvoiceImportParseResponse(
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
				.map(SpreadsheetInvoiceParser::normalizeHeader)
				.toList();

		for (InvoiceImportField field : InvoiceImportField.values()) {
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

		for (InvoiceImportField field : InvoiceImportField.values()) {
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
			Sheet sheet = workbook.createSheet("Invoices");

			String[] headers = {
					"Invoice Type",
					"Invoice Number",
					"Contact Name",
					"Issue Date",
					"Due Date",
					"Status",
					"Tax Mode",
					"Description",
					"Quantity",
					"Unit Price",
					"Account Code",
					"Tax Type",
					"Discount %",
					"Reference",
					"Note"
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

			LocalDate today = LocalDate.now();
			LocalDate due = today.plusDays(30);

			String[][] samples = {
					{ "CUSTOMER", "INV-2026-101", "Acme Corporation", today.toString(), due.toString(), "DRAFT",
							"EXCLUSIVE", "Consulting Services", "2", "150.00", "200", "", "0", "PO-1001",
							"Monthly retainer" },
					{ "CUSTOMER", "INV-2026-101", "Acme Corporation", today.toString(), due.toString(), "DRAFT",
							"EXCLUSIVE", "Support Package", "1", "250.00", "200", "", "0", "PO-1001",
							"Monthly retainer" },
					{ "SUPPLIER", "BILL-9001", "Office Depot", today.toString(), due.toString(), "DRAFT",
							"EXCLUSIVE", "Office Supplies", "5", "45.00", "400", "", "0", "BILL-REF-1",
							"Stationery order" }
			};

			for (int r = 0; r < samples.length; r++) {
				Row row = sheet.createRow(r + 1);
				for (int c = 0; c < samples[r].length; c++) {
					row.createCell(c).setCellValue(samples[r][c]);
				}
			}

			for (int i = 0; i < headers.length; i++) {
				sheet.autoSizeColumn(i);
			}

			Sheet guide = workbook.createSheet("Instructions");
			String[][] guideRows = {
					{ "Field", "Details" },
					{ "Invoice Type", "CUSTOMER or SUPPLIER (or leave blank and pick a default in Step 2)" },
					{ "Invoice Number", "Optional for CUSTOMER (auto-generated or INV-..., max 13 chars). Required for SUPPLIER (max 13 chars). Repeat the same number across rows to create a multi-line invoice." },
					{ "Contact Name", "Required. Must match an existing contact name or account number in your organization." },
					{ "Issue Date / Due Date", "Format: YYYY-MM-DD. Due date must be on or after today and issue date." },
					{ "Status", "DRAFT, SUBMITTED, or AUTHORISED (defaults to DRAFT)." },
					{ "Tax Mode", "EXCLUSIVE, INCLUSIVE, or NO_TAX (defaults to EXCLUSIVE)." },
					{ "Account Code", "Required unless a default Account Code is chosen in Step 2. Must exist in Chart of Accounts." }
			};
			for (int r = 0; r < guideRows.length; r++) {
				Row row = guide.createRow(r);
				row.createCell(0).setCellValue(guideRows[r][0]);
				row.createCell(1).setCellValue(guideRows[r][1]);
			}
			guide.autoSizeColumn(0);
			guide.autoSizeColumn(1);

			workbook.write(out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException("Failed to generate invoice import template workbook.", e);
		}
	}

	private String readCellValue(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
		if (cell == null) {
			return "";
		}
		if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
			LocalDate ld = cell.getLocalDateTimeCellValue().toLocalDate();
			return ld.toString();
		}
		String formatted = formatter.formatCellValue(cell, evaluator);
		return cleanCell(formatted);
	}

	private static String cleanCell(String raw) {
		return raw == null ? "" : raw.trim();
	}

	private static String normalizeHeader(String raw) {
		if (raw == null) {
			return "";
		}
		return raw.trim()
				.toLowerCase(Locale.ROOT)
				.replaceAll("[_\\-]+", " ")
				.replaceAll("\\s+", " ");
	}
}
