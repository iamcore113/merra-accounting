package org.merra.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.merra.dto.ContactImportParseResponse;
import org.springframework.mock.web.MockMultipartFile;

class SpreadsheetContactParserTest {

	private SpreadsheetContactParser parser;

	@BeforeEach
	void setUp() {
		parser = new SpreadsheetContactParser();
	}

	@Test
	void parsesXlsxWithNumericCellsMultiSheetAndAutoMapping() throws Exception {
		byte[] bytes;
		try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet1 = wb.createSheet("Summary");
			sheet1.createRow(0).createCell(0).setCellValue("Notes");

			Sheet sheet2 = wb.createSheet("Contacts");
			Row header = sheet2.createRow(0);
			header.createCell(0).setCellValue("Company Name");
			header.createCell(1).setCellValue("Email");
			header.createCell(2).setCellValue("CC Email");
			header.createCell(3).setCellValue("Account No");
			header.createCell(4).setCellValue("Contact Type");
			header.createCell(5).setCellValue("Email"); // duplicate header

			Row row1 = sheet2.createRow(1);
			row1.createCell(0).setCellValue("Acme Corp");
			row1.createCell(1).setCellValue("jane@acme.com");
			row1.createCell(2).setCellValue("billing@acme.com");
			row1.createCell(3).setCellValue(1001);
			row1.createCell(4).setCellValue("customer");
			row1.createCell(5).setCellValue("other@acme.com");

			// Blank row should be skipped
			sheet2.createRow(2);

			Row row3 = sheet2.createRow(3);
			row3.createCell(0).setCellValue("Beta Supplies");
			row3.createCell(1).setCellValue("ap@beta.com");
			row3.createCell(2).setCellValue("");
			row3.createCell(3).setCellValue(2002);
			row3.createCell(4).setCellValue("supplier");

			wb.write(out);
			bytes = out.toByteArray();
		}

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"contacts.xlsx",
				"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
				bytes);

		ContactImportParseResponse res = parser.parse(file, "Contacts", 1);

		assertThat(res.fileType()).isEqualTo("XLSX");
		assertThat(res.sheetNames()).containsExactly("Summary", "Contacts");
		assertThat(res.selectedSheet()).isEqualTo("Contacts");
		assertThat(res.columns()).hasSize(6);
		assertThat(res.columns().get(1).header()).isEqualTo("Email");
		assertThat(res.columns().get(5).header()).isEqualTo("Email (2)");
		assertThat(res.totalRows()).isEqualTo(2);
		assertThat(res.rows().get(0).get(3)).isEqualTo("1001"); // formatted without .0
		assertThat(res.suggestedMappings())
				.containsEntry("name", 0)
				.containsEntry("emailAddress", 1)
				.containsEntry("ccEmail", 2)
				.containsEntry("accountNumber", 3)
				.containsEntry("relationship", 4);
		assertThat(res.targetFields()).noneMatch(f -> f.key().equals("counterpartyKey") || f.key().equals("counterParty"));
	}

	@Test
	void parsesLegacyXlsWorkbook() throws Exception {
		byte[] bytes;
		try (HSSFWorkbook wb = new HSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet = wb.createSheet("Sheet1");
			Row header = sheet.createRow(0);
			header.createCell(0).setCellValue("Contact Name");
			header.createCell(1).setCellValue("Type");

			Row row = sheet.createRow(1);
			row.createCell(0).setCellValue("Legacy Vendor");
			row.createCell(1).setCellValue("supplier");

			wb.write(out);
			bytes = out.toByteArray();
		}

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"legacy.xls",
				"application/vnd.ms-excel",
				bytes);

		ContactImportParseResponse res = parser.parse(file, null, 1);

		assertThat(res.fileType()).isEqualTo("XLS");
		assertThat(res.totalRows()).isEqualTo(1);
		assertThat(res.rows().get(0).get(0)).isEqualTo("Legacy Vendor");
	}

	@Test
	void parsesCsvWithUtf8BomAndQuotedCommas() {
		String csv = "\uFEFFContact Name,Email Address,CC Email,Contact Type\n"
				+ "\"Acme, Inc.\",jane@acme.com,cc@acme.com,both\n"
				+ "\n"
				+ "Solo Buyer,solo@buyer.com,,customer\n";

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"contacts.csv",
				"text/csv",
				csv.getBytes(StandardCharsets.UTF_8));

		ContactImportParseResponse res = parser.parse(file, null, 1);

		assertThat(res.fileType()).isEqualTo("CSV");
		assertThat(res.totalRows()).isEqualTo(2);
		assertThat(res.rows().get(0).get(0)).isEqualTo("Acme, Inc.");
		assertThat(res.suggestedMappings())
				.containsEntry("name", 0)
				.containsEntry("emailAddress", 1)
				.containsEntry("ccEmail", 2)
				.containsEntry("relationship", 3);
	}

	@Test
	void generatesReadableTemplateWorkbook() throws Exception {
		byte[] template = parser.generateTemplateWorkbook();
		assertThat(template).isNotEmpty();

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"merra-contacts-import-template.xlsx",
				"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
				template);

		ContactImportParseResponse res = parser.parse(file, null, 1);
		assertThat(res.totalRows()).isEqualTo(3);
		assertThat(res.suggestedMappings()).containsKeys("name", "emailAddress", "ccEmail", "accountNumber", "relationship");
	}

	@Test
	void rejectsUnsupportedExtensionAndEmptyFile() {
		MockMultipartFile unsupported = new MockMultipartFile(
				"file", "contacts.txt", "text/plain", "a,b\n1,2".getBytes(StandardCharsets.UTF_8));
		assertThatThrownBy(() -> parser.parse(unsupported, null, 1))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Unsupported file format");

		MockMultipartFile empty = new MockMultipartFile(
				"file", "contacts.csv", "text/csv", new byte[0]);
		assertThatThrownBy(() -> parser.parse(empty, null, 1))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("non-empty");
	}
}
