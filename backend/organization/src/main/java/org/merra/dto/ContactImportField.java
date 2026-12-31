package org.merra.dto;

import java.util.List;

/**
 * Supported Merra Contact target fields for spreadsheet bulk import.
 * Intentionally excludes network counterparty fields (counterParty, counterpartyKey),
 * phone numbers, and addresses for v1.
 */
public enum ContactImportField {
	NAME("name", "Contact / Business Name", true, 255,
			"Required (or derived from First Name + Last Name).",
			List.of("name", "contactname", "businessname", "company", "companyname", "displayname", "legalname", "organization", "organizationname", "customername", "suppliername", "vendorname")),
	FIRST_NAME("firstName", "First Name", false, 255,
			"Primary contact person's first name.",
			List.of("firstname", "first", "givenname", "fname", "contactfirstname")),
	LAST_NAME("lastName", "Last Name", false, 255,
			"Primary contact person's last name.",
			List.of("lastname", "last", "surname", "familyname", "lname", "contactlastname")),
	EMAIL_ADDRESS("emailAddress", "Email Address", false, 100,
			"Primary email address (max 100 characters).",
			List.of("email", "emailaddress", "primaryemail", "contactemail", "mail", "emailid")),
	CC_EMAIL("ccEmail", "CC Email (Optional)", false, 255,
			"Optional CC email address (max 255 characters).",
			List.of("ccemail", "cc", "ccemailaddress", "secondaryemail", "billingemail", "copyemail", "altemail", "alternateemail")),
	ACCOUNT_NUMBER("accountNumber", "Account Number", false, 100,
			"4-digit code or PREFIX-#### (auto-prefixed CUST-/SUP-/BOTH-).",
			List.of("accountnumber", "accountno", "accountcode", "acctno", "acctnumber", "customercode", "suppliercode", "contactcode", "code", "ref", "reference")),
	RELATIONSHIP("relationship", "Contact Type (Customer / Supplier / Both)", false, 50,
			"Expected values: customer, supplier, vendor, both, or partner.",
			List.of("contacttype", "relationship", "relationshiptype", "type", "role", "category", "kind", "partytype")),
	TAX_NUMBER("taxNumber", "Tax / VAT Number", false, 100,
			"Tax ID, VAT, GST, or TIN number.",
			List.of("taxnumber", "taxid", "vat", "vatnumber", "vatid", "gst", "gstnumber", "tin", "taxno", "taxregistration")),
	COMPANY_NUMBER("companyNumber", "Company Registration Number", false, 100,
			"Business or company registration number.",
			List.of("companynumber", "companyreg", "companyregistration", "companyregistrationnumber", "regno", "registrationnumber", "crn", "businessnumber", "abn", "ein", "acn"));

	private final String key;
	private final String label;
	private final boolean required;
	private final int maxLength;
	private final String description;
	private final List<String> aliases;

	ContactImportField(
			String key,
			String label,
			boolean required,
			int maxLength,
			String description,
			List<String> aliases) {
		this.key = key;
		this.label = label;
		this.required = required;
		this.maxLength = maxLength;
		this.description = description;
		this.aliases = aliases;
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

	public int getMaxLength() {
		return maxLength;
	}

	public String getDescription() {
		return description;
	}

	public List<String> getAliases() {
		return aliases;
	}
}
