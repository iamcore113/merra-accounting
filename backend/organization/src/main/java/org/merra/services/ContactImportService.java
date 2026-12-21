package org.merra.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.merra.dto.ContactImportCommitRequest;
import org.merra.dto.ContactImportCommitResponse;
import org.merra.dto.ContactImportCommitResponse.ContactImportRowResult;
import org.merra.dto.ContactImportDuplicateStrategy;
import org.merra.dto.ContactImportParseResponse;
import org.merra.dto.ContactImportPreviewRequest;
import org.merra.dto.ContactImportPreviewResponse;
import org.merra.dto.ContactImportPreviewRow;
import org.merra.dto.ContactImportRowCandidate;
import org.merra.entities.Contact;
import org.merra.entities.Organization;
import org.merra.exceptions.OrganizationExceptions;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.OrganizationAccessGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.EntityNotFoundException;

@Service
public class ContactImportService {

	private static final Pattern EMAIL_PATTERN = Pattern.compile(
			"^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");
	private static final Set<String> ALLOWED_STATUSES = Set.of("ACTIVE", "ARCHIVED");
	private static final Set<String> TRUE_VALUES = Set.of("true", "yes", "y", "1", "t", "x");
	private static final Set<String> FALSE_VALUES = Set.of("false", "no", "n", "0", "f");

	private final UserWorkspaceStateRepository userWorkspaceStateRepository;
	private final ContactRepository contactRepository;
	private final SpreadsheetContactParser spreadsheetContactParser;
	private final OrganizationAccessGuard organizationAccessGuard;

	public ContactImportService(
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			ContactRepository contactRepository,
			SpreadsheetContactParser spreadsheetContactParser) {
		this(userWorkspaceStateRepository, contactRepository, spreadsheetContactParser, null);
	}

	@Autowired
	public ContactImportService(
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			ContactRepository contactRepository,
			SpreadsheetContactParser spreadsheetContactParser,
			@Autowired(required = false) OrganizationAccessGuard organizationAccessGuard) {
		this.userWorkspaceStateRepository = userWorkspaceStateRepository;
		this.contactRepository = contactRepository;
		this.spreadsheetContactParser = spreadsheetContactParser;
		this.organizationAccessGuard = organizationAccessGuard;
	}

	public ContactImportParseResponse parseFile(MultipartFile file, String sheetName, Integer headerRowIndex) {
		// Ensure caller belongs to a current organization context before parsing
		getCurrentOrganization();
		return spreadsheetContactParser.parse(file, sheetName, headerRowIndex);
	}

	public byte[] downloadTemplate() {
		return spreadsheetContactParser.generateTemplateWorkbook();
	}

	public ContactImportPreviewResponse preview(ContactImportPreviewRequest request) {
		Organization currentOrg = getCurrentOrganization();
		return evaluateRows(
				currentOrg,
				request.rows(),
				Boolean.TRUE.equals(request.defaultIsCustomer()),
				Boolean.TRUE.equals(request.defaultIsSupplier()),
				request.defaultContactStatus(),
				request.duplicateStrategy());
	}

	@Transactional
	public ContactImportCommitResponse commit(ContactImportCommitRequest request) {
		Organization currentOrg = getCurrentOrganization();
		List<ContactImportRowCandidate> candidates = request.rows();
		if (candidates.size() > SpreadsheetContactParser.MAX_IMPORT_ROWS) {
			throw new IllegalArgumentException(
					"Maximum " + SpreadsheetContactParser.MAX_IMPORT_ROWS + " contacts can be imported at once.");
		}

		ContactImportDuplicateStrategy strategy = request.duplicateStrategy();
		ContactImportPreviewResponse preview = evaluateRows(
				currentOrg,
				candidates,
				Boolean.TRUE.equals(request.defaultIsCustomer()),
				Boolean.TRUE.equals(request.defaultIsSupplier()),
				request.defaultContactStatus(),
				strategy);

		if (strategy == ContactImportDuplicateStrategy.FAIL && (preview.duplicateCount() > 0 || preview.errorCount() > 0)) {
			throw new IllegalArgumentException(
					"Import cancelled because " + (preview.duplicateCount() + preview.errorCount())
							+ " row(s) have duplicates or validation errors. Fix or deselect them and try again.");
		}

		List<ContactImportRowResult> results = new ArrayList<>();
		List<Contact> toSave = new ArrayList<>();
		List<Integer> savedRowIndexes = new ArrayList<>();
		int skippedCount = 0;
		int failedCount = 0;

		for (ContactImportPreviewRow row : preview.rows()) {
			if ("ERROR".equals(row.status())) {
				failedCount++;
				results.add(new ContactImportRowResult(
						row.rowNumber(),
						row.name(),
						row.accountNumber(),
						"FAILED",
						null,
						String.join("; ", row.errors())));
				continue;
			}
			if (row.duplicate()) {
				skippedCount++;
				String reason = row.warnings().isEmpty() ? "Duplicate skipped" : String.join("; ", row.warnings());
				results.add(new ContactImportRowResult(
						row.rowNumber(),
						row.name(),
						row.accountNumber(),
						"SKIPPED",
						null,
						reason));
				continue;
			}

			Contact contact = new Contact();
			contact.setOrganization(currentOrg);
			contact.setName(row.name());
			contact.setFirstName(row.firstName());
			contact.setLastName(row.lastName());
			contact.setEmailAddress(row.emailAddress());
			contact.setCcEmail(row.ccEmail());
			contact.setAccountNumber(row.accountNumber());
			contact.setIsCustomer(row.isCustomer());
			contact.setIsSupplier(row.isSupplier());
			contact.setTaxNumber(row.taxNumber());
			contact.setCompanyNumber(row.companyNumber());
			contact.setContactStatus(row.contactStatus());
			contact.setExcludeFromInvoiceReminders(row.excludeFromInvoiceReminders());
			contact.setIsTenant(false);
			contact.setCounterParty(null);
			contact.setCounterpartyKey(null);

			savedRowIndexes.add(results.size());
			results.add(new ContactImportRowResult(
					row.rowNumber(),
					row.name(),
					row.accountNumber(),
					"IMPORTED",
					null,
					"Imported successfully"));
			toSave.add(contact);
		}

		if (!toSave.isEmpty()) {
			List<Contact> saved = contactRepository.saveAll(toSave);
			for (int i = 0; i < saved.size(); i++) {
				int resultIdx = savedRowIndexes.get(i);
				ContactImportRowResult existing = results.get(resultIdx);
				Contact persisted = saved.get(i);
				results.set(resultIdx, new ContactImportRowResult(
						existing.rowNumber(),
						persisted.getName(),
						persisted.getAccountNumber(),
						"IMPORTED",
						persisted.getId(),
						"Imported successfully"));
			}
		}

		return new ContactImportCommitResponse(toSave.size(), skippedCount, failedCount, results);
	}

	private ContactImportPreviewResponse evaluateRows(
			Organization currentOrg,
			List<ContactImportRowCandidate> candidates,
			boolean defaultIsCustomer,
			boolean defaultIsSupplier,
			String defaultStatusRaw,
			ContactImportDuplicateStrategy strategy) {
		if (candidates == null || candidates.isEmpty()) {
			throw new IllegalArgumentException("At least one contact row is required.");
		}
		if (candidates.size() > SpreadsheetContactParser.MAX_IMPORT_ROWS) {
			throw new IllegalArgumentException(
					"Maximum " + SpreadsheetContactParser.MAX_IMPORT_ROWS + " contacts can be evaluated at once.");
		}

		UUID orgId = currentOrg.getId();
		Set<String> existingOrgAccountNumbers = new HashSet<>(contactRepository.findAccountNumbersLowerByOrganizationId(orgId));
		Set<String> existingOrgNames = new HashSet<>(contactRepository.findNamesLowerByOrganizationId(orgId));
		Set<String> existingGlobalNames = new HashSet<>(contactRepository.findAllNamesLower());

		Map<String, Integer> seenNamesInBatch = new HashMap<>();
		Map<String, Integer> seenAccountNumbersInBatch = new HashMap<>();

		String defaultStatus = normalizeStatus(defaultStatusRaw, "ACTIVE");

		List<ContactImportPreviewRow> previewRows = new ArrayList<>();
		int readyCount = 0;
		int warningCount = 0;
		int duplicateCount = 0;
		int errorCount = 0;

		for (ContactImportRowCandidate c : candidates) {
			List<String> errors = new ArrayList<>();
			List<String> warnings = new ArrayList<>();
			List<String> duplicateFields = new ArrayList<>();

			String firstName = trimToNull(c.firstName());
			String lastName = trimToNull(c.lastName());
			String name = trimToNull(c.name());
			if (name == null) {
				String combined = ((firstName != null ? firstName : "") + " " + (lastName != null ? lastName : "")).trim();
				name = combined.isEmpty() ? null : combined;
				if (name != null) {
					warnings.add("Name derived from first and last name");
				}
			}

			if (name == null) {
				errors.add("Contact name (or first/last name) is required");
			} else if (name.length() > 255) {
				errors.add("Contact name exceeds maximum length of 255 characters");
			}
			if (firstName != null && firstName.length() > 255) {
				errors.add("First name exceeds maximum length of 255 characters");
			}
			if (lastName != null && lastName.length() > 255) {
				errors.add("Last name exceeds maximum length of 255 characters");
			}

			String emailAddress = trimToNull(c.emailAddress());
			if (emailAddress != null) {
				if (emailAddress.length() > 100) {
					errors.add("Email address exceeds maximum length of 100 characters");
				} else if (!EMAIL_PATTERN.matcher(emailAddress).matches()) {
					errors.add("Invalid email address: " + emailAddress);
				}
			}

			String ccEmail = trimToNull(c.ccEmail());
			if (ccEmail != null) {
				if (ccEmail.length() > 255) {
					errors.add("CC email exceeds maximum length of 255 characters");
				} else if (!EMAIL_PATTERN.matcher(ccEmail).matches()) {
					errors.add("Invalid CC email address: " + ccEmail);
				}
			}

			// Resolve contact type (customer / supplier / both)
			boolean[] rel = resolveRelationship(c, defaultIsCustomer, defaultIsSupplier, errors);
			boolean isCustomer = rel[0];
			boolean isSupplier = rel[1];

			if (!isCustomer && !isSupplier && errors.stream().noneMatch(e -> e.startsWith("Invalid contact type"))) {
				errors.add("Contact type must be customer, supplier, or both");
			}

			// Account number normalization matching ContactService
			String rawAccountNumber = trimToNull(c.accountNumber());
			String accountNumber = null;
			if (rawAccountNumber != null) {
				accountNumber = normalizeAccountNumber(rawAccountNumber, isCustomer, isSupplier);
				if (accountNumber.length() > 100) {
					errors.add("Account number exceeds maximum length of 100 characters");
				}
			}

			String taxNumber = trimToNull(c.taxNumber());
			if (taxNumber != null && taxNumber.length() > 100) {
				errors.add("Tax number exceeds maximum length of 100 characters");
			}

			String companyNumber = trimToNull(c.companyNumber());
			if (companyNumber != null && companyNumber.length() > 100) {
				errors.add("Company number exceeds maximum length of 100 characters");
			}

			String statusRaw = trimToNull(c.contactStatus());
			String contactStatus = defaultStatus;
			if (statusRaw != null) {
				String upper = statusRaw.toUpperCase(Locale.ROOT);
				if (ALLOWED_STATUSES.contains(upper)) {
					contactStatus = upper;
				} else {
					errors.add("Invalid status '" + statusRaw + "' (expected ACTIVE or ARCHIVED)");
				}
			}

			boolean excludeFromReminders = false;
			String excludeRaw = trimToNull(c.excludeFromInvoiceReminders());
			if (excludeRaw != null) {
				Boolean parsed = parseBoolean(excludeRaw);
				if (parsed == null) {
					errors.add("Invalid value '" + excludeRaw + "' for Exclude from Invoice Reminders (use true/false or yes/no)");
				} else {
					excludeFromReminders = parsed;
				}
			}

			// Permission checks per row
			if (organizationAccessGuard != null && (isCustomer || isSupplier)) {
				try {
					organizationAccessGuard.checkContactWrite(isCustomer, isSupplier);
				} catch (AccessDeniedException ex) {
					errors.add(ex.getMessage());
				}
				if (excludeFromReminders) {
					try {
						organizationAccessGuard.checkInvoiceRemindersManage();
					} catch (AccessDeniedException ex) {
						errors.add(ex.getMessage());
					}
				}
			}

			// Duplicate checks (name globally + org-aware message, accountNumber per org, and in-batch)
			boolean isDuplicate = false;
			if (name != null) {
				String nameKey = name.toLowerCase(Locale.ROOT);
				if (existingOrgNames.contains(nameKey)) {
					isDuplicate = true;
					duplicateFields.add("name");
					addDuplicateMessage(strategy, errors, warnings,
							"Contact name '" + name + "' already exists in this organization");
				} else if (existingGlobalNames.contains(nameKey)) {
					isDuplicate = true;
					duplicateFields.add("name");
					addDuplicateMessage(strategy, errors, warnings,
							"Contact name '" + name + "' is already in use globally (unique constraint)");
				} else if (seenNamesInBatch.containsKey(nameKey)) {
					isDuplicate = true;
					duplicateFields.add("name");
					addDuplicateMessage(strategy, errors, warnings,
							"Duplicate contact name '" + name + "' (already appears in row " + seenNamesInBatch.get(nameKey) + ")");
				} else {
					seenNamesInBatch.put(nameKey, c.rowNumber());
				}
			}

			if (accountNumber != null) {
				String accKey = accountNumber.toLowerCase(Locale.ROOT);
				if (existingOrgAccountNumbers.contains(accKey)) {
					isDuplicate = true;
					duplicateFields.add("accountNumber");
					addDuplicateMessage(strategy, errors, warnings,
							"Account number '" + accountNumber + "' already exists in this organization");
				} else if (seenAccountNumbersInBatch.containsKey(accKey)) {
					isDuplicate = true;
					duplicateFields.add("accountNumber");
					addDuplicateMessage(strategy, errors, warnings,
							"Duplicate account number '" + accountNumber + "' (already appears in row " + seenAccountNumbersInBatch.get(accKey) + ")");
				} else {
					seenAccountNumbersInBatch.put(accKey, c.rowNumber());
				}
			}

			String rowStatus;
			boolean selectable;
			if (!errors.isEmpty()) {
				rowStatus = "ERROR";
				selectable = false;
				errorCount++;
				if (isDuplicate) {
					duplicateCount++;
				}
			} else if (isDuplicate) {
				rowStatus = "DUPLICATE";
				selectable = false;
				duplicateCount++;
			} else if (!warnings.isEmpty()) {
				rowStatus = "WARNING";
				selectable = true;
				warningCount++;
				readyCount++;
			} else {
				rowStatus = "READY";
				selectable = true;
				readyCount++;
			}

			previewRows.add(new ContactImportPreviewRow(
					c.rowNumber(),
					name,
					firstName,
					lastName,
					emailAddress,
					ccEmail,
					accountNumber,
					isCustomer,
					isSupplier,
					formatRelationshipLabel(isCustomer, isSupplier),
					taxNumber,
					companyNumber,
					contactStatus,
					excludeFromReminders,
					rowStatus,
					isDuplicate,
					duplicateFields,
					errors,
					warnings,
					selectable));
		}

		return new ContactImportPreviewResponse(
				previewRows,
				previewRows.size(),
				readyCount,
				warningCount,
				duplicateCount,
				errorCount);
	}

	private void addDuplicateMessage(
			ContactImportDuplicateStrategy strategy,
			List<String> errors,
			List<String> warnings,
			String message) {
		if (strategy == ContactImportDuplicateStrategy.FAIL) {
			errors.add(message);
		} else {
			warnings.add(message);
		}
	}

	private boolean[] resolveRelationship(
			ContactImportRowCandidate c,
			boolean defaultIsCustomer,
			boolean defaultIsSupplier,
			List<String> errors) {
		String rawCust = trimToNull(c.isCustomer());
		String rawSup = trimToNull(c.isSupplier());
		String rawRel = trimToNull(c.relationship());

		if (rawCust != null || rawSup != null) {
			Boolean cust = rawCust != null ? parseBoolean(rawCust) : Boolean.FALSE;
			Boolean sup = rawSup != null ? parseBoolean(rawSup) : Boolean.FALSE;
			if (rawCust != null && cust == null) {
				errors.add("Invalid Is Customer value '" + rawCust + "' (use true/false or yes/no)");
				cust = Boolean.FALSE;
			}
			if (rawSup != null && sup == null) {
				errors.add("Invalid Is Supplier value '" + rawSup + "' (use true/false or yes/no)");
				sup = Boolean.FALSE;
			}
			if (!Boolean.TRUE.equals(cust) && !Boolean.TRUE.equals(sup)) {
				return new boolean[] { defaultIsCustomer, defaultIsSupplier };
			}
			return new boolean[] { Boolean.TRUE.equals(cust), Boolean.TRUE.equals(sup) };
		}

		if (rawRel != null) {
			String norm = rawRel.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
			return switch (norm) {
				case "customer", "client", "cust", "buyer" -> new boolean[] { true, false };
				case "supplier", "vendor", "sup", "seller" -> new boolean[] { false, true };
				case "both", "partner", "customersupplier", "suppliercustomer", "customerandsupplier", "supplierandcustomer", "all" -> new boolean[] { true, true };
				default -> {
					errors.add("Invalid contact type '" + rawRel + "' (expected: customer, supplier, vendor, both, or partner)");
					yield new boolean[] { false, false };
				}
			};
		}

		return new boolean[] { defaultIsCustomer, defaultIsSupplier };
	}

	private String normalizeAccountNumber(String raw, boolean isCustomer, boolean isSupplier) {
		String expectedPrefix = (isCustomer && isSupplier) ? "BOTH" : isSupplier ? "SUP" : "CUST";
		String accNum = raw.trim().toUpperCase(Locale.ROOT);
		if (accNum.matches("^[A-Z]+-\\d{4}$")) {
			String digits = accNum.substring(accNum.indexOf('-') + 1);
			return expectedPrefix + "-" + digits;
		}
		if (accNum.matches("^\\d{4}$")) {
			return expectedPrefix + "-" + accNum;
		}
		return accNum;
	}

	private String formatRelationshipLabel(boolean isCustomer, boolean isSupplier) {
		if (isCustomer && isSupplier) {
			return "Both";
		}
		if (isSupplier) {
			return "Supplier";
		}
		if (isCustomer) {
			return "Customer";
		}
		return "None";
	}

	private Boolean parseBoolean(String value) {
		String lower = value.trim().toLowerCase(Locale.ROOT);
		if (TRUE_VALUES.contains(lower)) {
			return Boolean.TRUE;
		}
		if (FALSE_VALUES.contains(lower)) {
			return Boolean.FALSE;
		}
		return null;
	}

	private String normalizeStatus(String status, String fallback) {
		if (status == null || status.isBlank()) {
			return fallback;
		}
		String upper = status.trim().toUpperCase(Locale.ROOT);
		return ALLOWED_STATUSES.contains(upper) ? upper : fallback;
	}

	private String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private Organization getCurrentOrganization() {
		return userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));
	}
}
