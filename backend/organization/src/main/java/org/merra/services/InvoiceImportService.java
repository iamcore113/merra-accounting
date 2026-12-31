package org.merra.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.merra.dto.CreateInvoiceRequest;
import org.merra.dto.InvoiceImportCommitRequest;
import org.merra.dto.InvoiceImportCommitResponse;
import org.merra.dto.InvoiceImportCommitResponse.InvoiceImportRowResult;
import org.merra.dto.InvoiceImportDuplicateStrategy;
import org.merra.dto.InvoiceImportParseResponse;
import org.merra.dto.InvoiceImportPreviewRequest;
import org.merra.dto.InvoiceImportPreviewResponse;
import org.merra.dto.InvoiceImportPreviewRow;
import org.merra.dto.InvoiceImportRowCandidate;
import org.merra.entities.Account;
import org.merra.entities.Contact;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceType;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.exceptions.OrganizationExceptions;
import org.merra.repositories.AccountRepository;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.InvoiceTypeRepository;
import org.merra.repositories.LineItemRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.repositories.projections.ContactsByOrganizationSelection;
import org.merra.security.OrganizationAccessGuard;
import org.merra.utilities.InvoiceConstants;
import org.merra.utilities.PaymentTermsCalculator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.EntityNotFoundException;

@Service
public class InvoiceImportService {

	private static final Set<String> ALLOWED_STATUSES = Set.of("DRAFT", "SUBMITTED", "AUTHORISED");
	private static final Set<String> ALLOWED_LINE_AMOUNT_TYPES = Set.of("EXCLUSIVE", "INCLUSIVE", "NO_TAX");

	private final UserWorkspaceStateRepository userWorkspaceStateRepository;
	private final ContactRepository contactRepository;
	private final AccountRepository accountRepository;
	private final InvoiceRepository invoiceRepository;
	private final InvoiceTypeRepository invoiceTypeRepository;
	private final InvoiceService invoiceService;
	private final SpreadsheetInvoiceParser spreadsheetInvoiceParser;
	private final OrganizationAccessGuard organizationAccessGuard;
	private final LineItemRepository lineItemRepository;

	public InvoiceImportService(
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			ContactRepository contactRepository,
			AccountRepository accountRepository,
			InvoiceRepository invoiceRepository,
			InvoiceTypeRepository invoiceTypeRepository,
			InvoiceService invoiceService,
			SpreadsheetInvoiceParser spreadsheetInvoiceParser) {
		this(userWorkspaceStateRepository, contactRepository, accountRepository, invoiceRepository,
				invoiceTypeRepository, invoiceService, spreadsheetInvoiceParser, null, null);
	}

	public InvoiceImportService(
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			ContactRepository contactRepository,
			AccountRepository accountRepository,
			InvoiceRepository invoiceRepository,
			InvoiceTypeRepository invoiceTypeRepository,
			InvoiceService invoiceService,
			SpreadsheetInvoiceParser spreadsheetInvoiceParser,
			OrganizationAccessGuard organizationAccessGuard) {
		this(userWorkspaceStateRepository, contactRepository, accountRepository, invoiceRepository,
				invoiceTypeRepository, invoiceService, spreadsheetInvoiceParser, organizationAccessGuard, null);
	}

	@Autowired
	public InvoiceImportService(
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			ContactRepository contactRepository,
			AccountRepository accountRepository,
			InvoiceRepository invoiceRepository,
			InvoiceTypeRepository invoiceTypeRepository,
			InvoiceService invoiceService,
			SpreadsheetInvoiceParser spreadsheetInvoiceParser,
			@Autowired(required = false) OrganizationAccessGuard organizationAccessGuard,
			@Autowired(required = false) LineItemRepository lineItemRepository) {
		this.userWorkspaceStateRepository = userWorkspaceStateRepository;
		this.contactRepository = contactRepository;
		this.accountRepository = accountRepository;
		this.invoiceRepository = invoiceRepository;
		this.invoiceTypeRepository = invoiceTypeRepository;
		this.invoiceService = invoiceService;
		this.spreadsheetInvoiceParser = spreadsheetInvoiceParser;
		this.organizationAccessGuard = organizationAccessGuard;
		this.lineItemRepository = lineItemRepository;
	}

	public InvoiceImportParseResponse parseFile(MultipartFile file, String sheetName, Integer headerRowIndex) {
		getCurrentOrganization();
		return spreadsheetInvoiceParser.parse(file, sheetName, headerRowIndex);
	}

	public byte[] downloadTemplate() {
		return spreadsheetInvoiceParser.generateTemplateWorkbook();
	}

	public InvoiceImportPreviewResponse preview(InvoiceImportPreviewRequest request) {
		Organization currentOrg = getCurrentOrganization();
		return evaluateRows(
				currentOrg,
				request.rows(),
				request.defaultInvoiceType(),
				request.defaultStatus(),
				request.defaultLineAmountType(),
				request.defaultAccountCode());
	}

	public InvoiceImportCommitResponse commit(InvoiceImportCommitRequest request) {
		Organization currentOrg = getCurrentOrganization();
		List<InvoiceImportRowCandidate> candidates = request.rows();
		if (candidates.size() > SpreadsheetInvoiceParser.MAX_IMPORT_ROWS) {
			throw new IllegalArgumentException(
					"Maximum " + SpreadsheetInvoiceParser.MAX_IMPORT_ROWS + " invoice rows can be imported at once.");
		}

		InvoiceImportDuplicateStrategy strategy = request.duplicateStrategy();
		InvoiceImportPreviewResponse preview = evaluateRows(
				currentOrg,
				candidates,
				request.defaultInvoiceType(),
				request.defaultStatus(),
				request.defaultLineAmountType(),
				request.defaultAccountCode());

		if (strategy == InvoiceImportDuplicateStrategy.FAIL
				&& (preview.duplicateCount() > 0 || preview.errorCount() > 0)) {
			throw new IllegalArgumentException(
					"Import cancelled because " + (preview.duplicateCount() + preview.errorCount())
							+ " row(s) have duplicates or validation errors. Fix or deselect them and try again.");
		}

		Map<String, UUID> contactIdLookup = buildContactIdLookup(currentOrg.getId());
		Map<String, UUID> invoiceTypeIdLookup = buildInvoiceTypeIdLookup();
		Map<String, UUID> lineItemIdLookup = buildLineItemLookup(currentOrg.getId());

		List<InvoiceImportRowResult> results = new ArrayList<>();
		int importedCount = 0;
		int skippedCount = 0;
		int failedCount = 0;

		// Group valid non-duplicate rows into invoices (by type + invoiceNumber when provided, or per-row when blank)
		Map<String, List<InvoiceImportPreviewRow>> groupedInvoices = new LinkedHashMap<>();
		int anonymousSeq = 0;

		for (InvoiceImportPreviewRow row : preview.rows()) {
			if ("ERROR".equals(row.rowStatus())) {
				failedCount++;
				results.add(new InvoiceImportRowResult(
						row.rowNumber(),
						row.invoiceNumber(),
						row.invoiceType(),
						row.resolvedContactName() != null ? row.resolvedContactName() : row.contact(),
						"FAILED",
						String.join("; ", row.errors())));
				continue;
			}
			if (row.duplicate()) {
				skippedCount++;
				String reason = row.warnings().isEmpty() ? "Duplicate invoice number skipped" : String.join("; ", row.warnings());
				results.add(new InvoiceImportRowResult(
						row.rowNumber(),
						row.invoiceNumber(),
						row.invoiceType(),
						row.resolvedContactName() != null ? row.resolvedContactName() : row.contact(),
						"SKIPPED",
						reason));
				continue;
			}

			String key;
			if (row.invoiceNumber() != null && !row.invoiceNumber().isBlank()) {
				key = row.invoiceType() + "::" + row.invoiceNumber().trim().toUpperCase(Locale.ROOT);
			} else {
				key = row.invoiceType() + "::AUTO::" + (++anonymousSeq);
			}
			groupedInvoices.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
		}

		for (List<InvoiceImportPreviewRow> group : groupedInvoices.values()) {
			InvoiceImportPreviewRow first = group.get(0);
			UUID invoiceTypeId = invoiceTypeIdLookup.get(first.invoiceType());
			UUID contactId = contactIdLookup.get(normalizeKey(first.resolvedContactName()));

			if (invoiceTypeId == null || contactId == null) {
				for (InvoiceImportPreviewRow r : group) {
					failedCount++;
					results.add(new InvoiceImportRowResult(
							r.rowNumber(),
							r.invoiceNumber(),
							r.invoiceType(),
							r.contact(),
							"FAILED",
							"Unable to resolve invoice type or contact."));
				}
				continue;
			}

			List<CreateInvoiceRequest.LineItems> lineItems = group.stream()
					.map(r -> new CreateInvoiceRequest.LineItems(
							resolveOrCreateLineItemId(currentOrg, r, lineItemIdLookup),
							r.description(),
							r.quantity(),
							r.unitAmount(),
							r.accountCode(),
							r.taxType() != null && !r.taxType().isBlank() ? r.taxType() : null,
							r.discountRate()))
					.toList();

			try {
				CreateInvoiceRequest createRequest = new CreateInvoiceRequest(
						invoiceTypeId,
						contactId,
						first.lineAmountType(),
						lineItems,
						LocalDate.parse(first.issueDate()),
						LocalDate.parse(first.dueDate()),
						first.status(),
						true,
						first.reference(),
						first.invoiceNumber() != null && !first.invoiceNumber().isBlank() ? first.invoiceNumber() : null,
						first.note());

				invoiceService.createNewInvoiceObject(createRequest);
				importedCount += group.size();
				for (InvoiceImportPreviewRow r : group) {
					results.add(new InvoiceImportRowResult(
							r.rowNumber(),
							r.invoiceNumber(),
							r.invoiceType(),
							r.resolvedContactName(),
							"IMPORTED",
							group.size() > 1
									? "Imported as line item of invoice (" + group.size() + " lines)"
									: "Imported successfully"));
				}
			} catch (Exception e) {
				for (InvoiceImportPreviewRow r : group) {
					failedCount++;
					results.add(new InvoiceImportRowResult(
							r.rowNumber(),
							r.invoiceNumber(),
							r.invoiceType(),
							r.resolvedContactName() != null ? r.resolvedContactName() : r.contact(),
							"FAILED",
							e.getMessage() != null ? e.getMessage() : "Failed to create invoice"));
				}
			}
		}

		return new InvoiceImportCommitResponse(importedCount, skippedCount, failedCount, results);
	}

	private InvoiceImportPreviewResponse evaluateRows(
			Organization org,
			List<InvoiceImportRowCandidate> candidates,
			String defaultInvoiceType,
			String defaultStatus,
			String defaultLineAmountType,
			String defaultAccountCode) {

		List<ContactsByOrganizationSelection> contacts = contactRepository.findContactsByOrganizationId(org.getId());
		Map<String, ContactsByOrganizationSelection> contactByNameOrAccount = new HashMap<>();
		for (ContactsByOrganizationSelection c : contacts) {
			if (c.getName() != null && !c.getName().isBlank()) {
				contactByNameOrAccount.putIfAbsent(normalizeKey(c.getName()), c);
			}
			if (c.getAccountNumber() != null && !c.getAccountNumber().isBlank()) {
				contactByNameOrAccount.putIfAbsent(normalizeKey(c.getAccountNumber()), c);
			}
		}

		Set<String> validAccountCodes = new HashSet<>();
		for (Account acc : accountRepository.findAccountByOrganizationId(org.getId())) {
			if (acc.getCode() != null && !acc.getCode().isBlank()) {
				validAccountCodes.add(acc.getCode().trim().toUpperCase(Locale.ROOT));
			}
		}

		Set<String> existingCustomerNumbers = new HashSet<>();
		for (Invoice inv : invoiceRepository.findAllByOrganizationId(org.getId())) {
			if (inv.getInvoiceNumber() != null && !inv.getInvoiceNumber().isBlank()) {
				existingCustomerNumbers.add(inv.getInvoiceNumber().trim().toUpperCase(Locale.ROOT));
			}
		}

		List<InvoiceImportPreviewRow> evaluated = new ArrayList<>(candidates.size());
		int readyCount = 0;
		int warningCount = 0;
		int duplicateCount = 0;
		int errorCount = 0;

		LocalDate today = LocalDate.now();
		String resolvedDefaultType = normalizeInvoiceType(defaultInvoiceType);
		String resolvedDefaultStatus = normalizeStatus(defaultStatus, "DRAFT");
		String resolvedDefaultTaxMode = normalizeLineAmountType(defaultLineAmountType, "EXCLUSIVE");
		String resolvedDefaultAccount = trimOrNull(defaultAccountCode);

		for (InvoiceImportRowCandidate raw : candidates) {
			List<String> errors = new ArrayList<>();
			List<String> warnings = new ArrayList<>();
			List<String> duplicateFields = new ArrayList<>();

			String typeRaw = trimOrNull(raw.invoiceType());
			String invoiceType = typeRaw != null ? normalizeInvoiceType(typeRaw) : resolvedDefaultType;
			if (invoiceType == null) {
				errors.add("Invoice Type must be CUSTOMER or SUPPLIER.");
				invoiceType = "CUSTOMER";
			}

			String invoiceNumber = trimOrNull(raw.invoiceNumber());
			String contactInput = trimOrNull(raw.contact());
			ContactsByOrganizationSelection matchedContact = contactInput != null
					? contactByNameOrAccount.get(normalizeKey(contactInput))
					: null;

			if (contactInput == null) {
				errors.add("Contact Name / Account # is required.");
			} else if (matchedContact == null) {
				errors.add("Contact '" + contactInput + "' was not found in this organization.");
			} else {
				boolean isCust = Boolean.TRUE.equals(matchedContact.getIsCustomer());
				boolean isSupp = Boolean.TRUE.equals(matchedContact.getIsSupplier());
				if ("CUSTOMER".equals(invoiceType) && !isCust) {
					errors.add("Contact '" + matchedContact.getName() + "' is not marked as a Customer.");
				} else if ("SUPPLIER".equals(invoiceType) && !isSupp) {
					errors.add("Contact '" + matchedContact.getName() + "' is not marked as a Supplier.");
				}
			}

			// Invoice number rules
			boolean isDuplicate = false;
			if ("CUSTOMER".equals(invoiceType)) {
				if (invoiceNumber == null) {
					warnings.add("Invoice number will be auto-generated.");
				} else {
					if (!invoiceNumber.toUpperCase(Locale.ROOT).startsWith("INV-")) {
						errors.add("Customer invoice number must start with 'INV-'.");
					}
					if (invoiceNumber.length() > 13) {
						errors.add("Invoice number must not exceed 13 characters.");
					}
					if (existingCustomerNumbers.contains(invoiceNumber.toUpperCase(Locale.ROOT))) {
						isDuplicate = true;
						duplicateFields.add("invoiceNumber");
						warnings.add("Invoice number '" + invoiceNumber + "' already exists.");
					}
				}
			} else {
				if (invoiceNumber == null) {
					errors.add("Invoice number is required for Supplier invoices.");
				} else if (invoiceNumber.length() > 13) {
					errors.add("Supplier invoice number must not exceed 13 characters.");
				}
			}

			// Dates
			LocalDate issueDate = parseDate(trimOrNull(raw.issueDate()), today, "Issue Date", errors);
			LocalDate defaultDue = computeDefaultImportDueDate(org, matchedContact, "SUPPLIER".equals(invoiceType), issueDate, today);
			LocalDate dueDate = parseDate(trimOrNull(raw.dueDate()), defaultDue, "Due Date", errors);
			if (dueDate != null && dueDate.isBefore(today)) {
				errors.add("Due Date must be today or a future date.");
			}
			if (issueDate != null && dueDate != null && dueDate.isBefore(issueDate)) {
				errors.add("Due Date cannot be earlier than Issue Date.");
			}

			// Status & Tax Mode
			String statusRaw = trimOrNull(raw.status());
			String status = statusRaw != null ? normalizeStatus(statusRaw, null) : resolvedDefaultStatus;
			if (status == null || !ALLOWED_STATUSES.contains(status)) {
				errors.add("Status must be DRAFT, SUBMITTED, or AUTHORISED.");
				status = "DRAFT";
			}

			String taxModeRaw = trimOrNull(raw.lineAmountType());
			String lineAmountType = taxModeRaw != null ? normalizeLineAmountType(taxModeRaw, null) : resolvedDefaultTaxMode;
			if (lineAmountType == null || !ALLOWED_LINE_AMOUNT_TYPES.contains(lineAmountType)) {
				errors.add("Tax Mode must be EXCLUSIVE, INCLUSIVE, or NO_TAX.");
				lineAmountType = "EXCLUSIVE";
			}

			// Line item fields
			String description = trimOrNull(raw.description());
			if (description == null) {
				errors.add("Line Description is required.");
			}

			Double quantity = parseDouble(trimOrNull(raw.quantity()), 1.0, "Quantity", errors);
			if (quantity != null && quantity < 1.0) {
				errors.add("Quantity must be at least 1.");
			}

			Double unitAmount = parseDouble(trimOrNull(raw.unitAmount()), null, "Unit Price", errors);
			if (unitAmount == null) {
				if (trimOrNull(raw.unitAmount()) == null) {
					errors.add("Unit Price is required.");
				}
			} else if (unitAmount < 0.0) {
				errors.add("Unit Price cannot be negative.");
			}

			String accountCode = trimOrNull(raw.accountCode());
			if (accountCode == null) {
				accountCode = resolvedDefaultAccount;
			}
			if (accountCode == null) {
				errors.add("Account Code is required (or choose a default Account Code).");
			} else if (!validAccountCodes.contains(accountCode.toUpperCase(Locale.ROOT))) {
				errors.add("Account Code '" + accountCode + "' was not found in Chart of Accounts.");
			}

			Integer discountRate = parseInteger(trimOrNull(raw.discountRate()), 0, "Discount %", errors);
			if (discountRate != null && (discountRate < 0 || discountRate > 100)) {
				errors.add("Discount % must be between 0 and 100.");
			}

			String reference = trimOrNull(raw.reference());
			String note = trimOrNull(raw.note());
			if (note != null && note.length() > 2000) {
				errors.add("Note must not exceed 2000 characters.");
			}

			String rowStatus;
			if (!errors.isEmpty()) {
				rowStatus = "ERROR";
				errorCount++;
			} else if (isDuplicate) {
				rowStatus = "DUPLICATE";
				duplicateCount++;
			} else if (!warnings.isEmpty()) {
				rowStatus = "WARNING";
				warningCount++;
			} else {
				rowStatus = "READY";
				readyCount++;
			}

			evaluated.add(new InvoiceImportPreviewRow(
					raw.rowNumber(),
					invoiceType,
					invoiceNumber,
					contactInput,
					matchedContact != null ? matchedContact.getName() : null,
					issueDate != null ? issueDate.toString() : today.toString(),
					dueDate != null ? dueDate.toString() : defaultDue.toString(),
					status,
					lineAmountType,
					description,
					quantity,
					unitAmount,
					accountCode,
					trimOrNull(raw.taxType()),
					discountRate != null ? discountRate : 0,
					reference,
					note,
					rowStatus,
					isDuplicate,
					duplicateFields,
					errors,
					warnings));
		}

		return new InvoiceImportPreviewResponse(
				candidates.size(),
				readyCount,
				warningCount,
				duplicateCount,
				errorCount,
				evaluated);
	}

	private Map<String, UUID> buildLineItemLookup(UUID orgId) {
		Map<String, UUID> map = new HashMap<>();
		if (lineItemRepository == null) {
			return map;
		}
		for (LineItem item : lineItemRepository.findAllByOrganizationIdOrderByNameAsc(orgId)) {
			if (item.getItemCode() != null && !item.getItemCode().isBlank()) {
				map.putIfAbsent(normalizeKey(item.getItemCode()), item.getId());
			}
			if (item.getName() != null && !item.getName().isBlank()) {
				map.putIfAbsent(normalizeKey(item.getName()), item.getId());
			}
			if (item.getDescription() != null && !item.getDescription().isBlank()) {
				map.putIfAbsent(normalizeKey(item.getDescription()), item.getId());
			}
		}
		return map;
	}

	private UUID resolveOrCreateLineItemId(
			Organization org,
			InvoiceImportPreviewRow row,
			Map<String, UUID> lineItemIdLookup) {
		if (lineItemRepository == null) {
			return null;
		}
		String desc = row.description() != null ? row.description().trim() : "";
		String key = normalizeKey(desc);
		UUID existingId = lineItemIdLookup.get(key);
		if (existingId != null) {
			return existingId;
		}

		String itemName = desc.length() > 150 ? desc.substring(0, 150) : desc;
		BigDecimal qty = BigDecimal.valueOf(row.quantity() != null ? row.quantity() : 1.0)
				.setScale(2, RoundingMode.HALF_UP);
		BigDecimal unitAmt = BigDecimal.valueOf(row.unitAmount() != null ? row.unitAmount() : 0.0)
				.setScale(2, RoundingMode.HALF_UP);

		LineItem newItem = new LineItem(
				org,
				null,
				itemName,
				desc,
				qty,
				unitAmt,
				row.accountCode());
		LineItem saved = lineItemRepository.save(newItem);
		if (saved.getId() != null) {
			lineItemIdLookup.putIfAbsent(key, saved.getId());
		}
		return saved.getId();
	}

	private Map<String, UUID> buildContactIdLookup(UUID orgId) {
		Map<String, UUID> map = new HashMap<>();
		for (ContactsByOrganizationSelection c : contactRepository.findContactsByOrganizationId(orgId)) {
			if (c.getName() != null) {
				map.putIfAbsent(normalizeKey(c.getName()), c.getId());
			}
		}
		return map;
	}

	private Map<String, UUID> buildInvoiceTypeIdLookup() {
		Map<String, UUID> map = new HashMap<>();
		for (InvoiceType type : invoiceTypeRepository.findAll()) {
			String upper = type.getType() != null ? type.getType().toUpperCase(Locale.ROOT) : "";
			if (upper.contains("CUSTOMER") || upper.contains("RECEIVABLE")) {
				map.put("CUSTOMER", type.getId());
			} else if (upper.contains("SUPPLIER") || upper.contains("PAYABLE")) {
				map.put("SUPPLIER", type.getId());
			}
		}
		return map;
	}

	private Organization getCurrentOrganization() {
		return userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));
	}

	private static String normalizeInvoiceType(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String upper = raw.trim().toUpperCase(Locale.ROOT);
		if (upper.equals("CUSTOMER") || upper.equals("CUSTOMER_INVOICE") || upper.equals("SALES")
				|| upper.equals("RECEIVABLE") || upper.equals("AR")) {
			return "CUSTOMER";
		}
		if (upper.equals("SUPPLIER") || upper.equals("SUPPLIER_INVOICE") || upper.equals("PURCHASES")
				|| upper.equals("BILL") || upper.equals("PAYABLE") || upper.equals("AP")) {
			return "SUPPLIER";
		}
		return null;
	}

	private static String normalizeStatus(String raw, String fallback) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		String upper = raw.trim().toUpperCase(Locale.ROOT);
		if ("APPROVED".equals(upper)) {
			return InvoiceConstants.INVOICE_STATUS_AUTHORISED;
		}
		return upper;
	}

	private static String normalizeLineAmountType(String raw, String fallback) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		String upper = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
		if (upper.contains("EXCL")) {
			return InvoiceConstants.INVOICE_LINE_AMOUNT_TYPE_EXCLUSIVE;
		}
		if (upper.contains("INCL")) {
			return InvoiceConstants.INVOICE_LINE_AMOUNT_TYPE_INCLUSIVE;
		}
		if (upper.contains("NO_TAX") || upper.equals("NONE") || upper.equals("NOTAX")) {
			return InvoiceConstants.INVOICE_LINE_AMOUNT_TYPE_NOTAX;
		}
		return upper;
	}

	private static LocalDate computeDefaultImportDueDate(
			Organization org,
			ContactsByOrganizationSelection matchedContact,
			boolean isSupplierInvoice,
			LocalDate issueDate,
			LocalDate today) {
		LocalDate baseDate = issueDate != null ? issueDate : today;
		Contact contactStub = null;
		if (matchedContact != null && matchedContact.getPaymentTerms() != null) {
			contactStub = new Contact();
			contactStub.setPaymentTerms(matchedContact.getPaymentTerms());
		}
		LocalDate resolved = PaymentTermsCalculator.resolveDefaultDueDate(org, contactStub, isSupplierInvoice, baseDate);
		if (resolved != null) {
			return resolved.isBefore(today) ? today : resolved;
		}
		LocalDate fallback = baseDate.plusDays(30);
		return fallback.isBefore(today) ? today : fallback;
	}

	private static LocalDate parseDate(String raw, LocalDate fallback, String fieldName, List<String> errors) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		try {
			return LocalDate.parse(raw.trim());
		} catch (DateTimeParseException e) {
			errors.add(fieldName + " '" + raw + "' must be in YYYY-MM-DD format.");
			return fallback;
		}
	}

	private static Double parseDouble(String raw, Double fallback, String fieldName, List<String> errors) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		String cleaned = raw.replaceAll("[$,\\s]", "");
		try {
			return Double.parseDouble(cleaned);
		} catch (NumberFormatException e) {
			errors.add(fieldName + " '" + raw + "' is not a valid number.");
			return null;
		}
	}

	private static Integer parseInteger(String raw, Integer fallback, String fieldName, List<String> errors) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		String cleaned = raw.replaceAll("[%,\\s]", "");
		try {
			return Integer.parseInt(cleaned);
		} catch (NumberFormatException e) {
			errors.add(fieldName + " '" + raw + "' must be a whole number.");
			return fallback;
		}
	}

	private static String trimOrNull(String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static String normalizeKey(String raw) {
		return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
	}
}
