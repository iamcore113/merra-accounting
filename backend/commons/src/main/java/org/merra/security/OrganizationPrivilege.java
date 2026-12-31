package org.merra.security;

/**
 * Fine-grained Spring Security authority constants implied by {@link org.merra.enums.OrganizationRole}
 * through the configured {@code RoleHierarchy}.
 */
public final class OrganizationPrivilege {

	private OrganizationPrivilege() {
	}

	// Account-level role names (always prefixed with ROLE_ when granted)
	public static final String ROLE_IDLE = "ROLE_IDLE";
	public static final String ROLE_USER = "ROLE_USER";

	// Organization administration & settings
	public static final String ORG_READ = "ORG_READ";
	public static final String ORG_SETTINGS_WRITE = "ORG_SETTINGS_WRITE";
	public static final String ORG_INVOICE_REMINDERS_READ = "ORG_INVOICE_REMINDERS_READ";
	public static final String ORG_INVOICE_REMINDERS_MANAGE = "ORG_INVOICE_REMINDERS_MANAGE";
	public static final String ORG_LINE_ITEMS_READ = "ORG_LINE_ITEMS_READ";
	public static final String ORG_LINE_ITEMS_MANAGE = "ORG_LINE_ITEMS_MANAGE";
	public static final String ORG_MEMBERS_MANAGE = "ORG_MEMBERS_MANAGE";
	public static final String ORG_INVITATIONS_MANAGE = "ORG_INVITATIONS_MANAGE";
	public static final String ORG_NETWORK_KEY_MANAGE = "ORG_NETWORK_KEY_MANAGE";

	// Chart of accounts
	public static final String ACCOUNT_READ = "ACCOUNT_READ";
	public static final String ACCOUNT_WRITE = "ACCOUNT_WRITE";

	// Contacts
	public static final String CONTACT_READ = "CONTACT_READ";
	public static final String CONTACT_CUSTOMER_WRITE = "CONTACT_CUSTOMER_WRITE";
	public static final String CONTACT_SUPPLIER_WRITE = "CONTACT_SUPPLIER_WRITE";
	public static final String CONTACT_WRITE = "CONTACT_WRITE";

	// Sales transactions (customer invoices, quotes)
	public static final String SALES_READ = "SALES_READ";
	public static final String SALES_DRAFT = "SALES_DRAFT";
	public static final String SALES_APPROVE = "SALES_APPROVE";
	public static final String SALES_VOID = "SALES_VOID";
	public static final String SALES_DELETE = "SALES_DELETE";

	// Purchase transactions (supplier bills)
	public static final String PURCHASES_READ = "PURCHASES_READ";
	public static final String PURCHASES_DRAFT = "PURCHASES_DRAFT";
	public static final String PURCHASES_APPROVE = "PURCHASES_APPROVE";
	public static final String PURCHASES_VOID = "PURCHASES_VOID";
	public static final String PURCHASES_DELETE = "PURCHASES_DELETE";

	// Accounting journals & tax
	public static final String JOURNAL_READ = "JOURNAL_READ";
	public static final String JOURNAL_WRITE = "JOURNAL_WRITE";
	public static final String TAX_READ = "TAX_READ";
}
