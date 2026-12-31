package org.merra.dto;

import java.util.List;

public enum InvoiceImportField {
	INVOICE_TYPE("invoiceType", "Invoice Type", false, 30,
			List.of("invoice type", "type", "category", "direction", "sales/purchases"),
			"CUSTOMER or SUPPLIER (optional if a default type is chosen)"),
	INVOICE_NUMBER("invoiceNumber", "Invoice Number", false, 13,
			List.of("invoice number", "invoice #", "invoice no", "inv no", "bill number", "bill #", "number"),
			"Required for supplier invoices (max 13 chars). Repeat the same number across rows to add multiple line items."),
	CONTACT("contact", "Contact Name / Account #", true, 255,
			List.of("contact", "contact name", "customer", "supplier", "vendor", "client", "contact account",
					"account number"),
			"Existing contact name or account number in your organization"),
	ISSUE_DATE("issueDate", "Issue Date", false, 20,
			List.of("issue date", "invoice date", "date", "bill date"),
			"YYYY-MM-DD (defaults to today if blank)"),
	DUE_DATE("dueDate", "Due Date", false, 20,
			List.of("due date", "payment due", "maturity date"),
			"YYYY-MM-DD (defaults to 30 days after issue date if blank)"),
	STATUS("status", "Status", false, 20,
			List.of("status", "invoice status"),
			"DRAFT, SUBMITTED, or AUTHORISED"),
	LINE_AMOUNT_TYPE("lineAmountType", "Tax Mode", false, 20,
			List.of("tax mode", "line amount type", "amounts are", "tax treatment"),
			"EXCLUSIVE, INCLUSIVE, or NO_TAX"),
	DESCRIPTION("description", "Line Description", true, 500,
			List.of("description", "line description", "item description", "item", "details", "service"),
			"Line item description"),
	QUANTITY("quantity", "Quantity", false, 20,
			List.of("quantity", "qty", "units"),
			"Numeric quantity >= 1 (defaults to 1 if blank)"),
	UNIT_AMOUNT("unitAmount", "Unit Price", true, 20,
			List.of("unit price", "unit amount", "price", "rate", "amount"),
			"Unit price >= 0"),
	ACCOUNT_CODE("accountCode", "Account Code", false, 50,
			List.of("account code", "account", "gl code", "gl account"),
			"Chart of Accounts code (e.g. 200 or 400)"),
	TAX_TYPE("taxType", "Tax Type", false, 50,
			List.of("tax type", "tax", "tax code"),
			"Optional tax type override (uses account default if blank)"),
	DISCOUNT_RATE("discountRate", "Discount %", false, 10,
			List.of("discount %", "discount rate", "discount"),
			"Optional discount percentage (0–100)"),
	REFERENCE("reference", "Reference", false, 255,
			List.of("reference", "ref", "po", "po number"),
			"Optional PO or reference number"),
	NOTE("note", "Note", false, 2000,
			List.of("note", "notes", "memo", "comments"),
			"Optional invoice note");

	private final String key;
	private final String label;
	private final boolean required;
	private final Integer maxLength;
	private final List<String> aliases;
	private final String description;

	InvoiceImportField(
			String key,
			String label,
			boolean required,
			Integer maxLength,
			List<String> aliases,
			String description) {
		this.key = key;
		this.label = label;
		this.required = required;
		this.maxLength = maxLength;
		this.aliases = aliases;
		this.description = description;
	}

	public String getKey() {
		return key;
	}

	public String getLabel() {
		return label;
	}

	public boolean isRequired() {
		return required;
	}

	public Integer getMaxLength() {
		return maxLength;
	}

	public List<String> getAliases() {
		return aliases;
	}

	public String getDescription() {
		return description;
	}
}
