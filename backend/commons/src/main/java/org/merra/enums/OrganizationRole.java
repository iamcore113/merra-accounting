package org.merra.enums;

import java.util.Optional;

/**
 * Canonical organization-scoped roles defining a user's permissions within a specific organization.
 */
public enum OrganizationRole {
	ADMINISTRATOR("Administrator", "Full access to the organization."),
	STANDARD("Standard", "Access to most everyday accounting operations, with some restrictions."),
	SALES("Sales", "Handles customer invoices, quotes and related sales transactions."),
	PURCHASES("Purchases", "Handles supplier bills and purchase transactions."),
	SALES_AND_PURCHASES("Sales and Purchases", "Handles both sales and purchasing operations."),
	DRAFT_SALES_AND_PURCHASES("Draft Sales and Purchases", "Can create draft transactions but cannot approve them."),
	VIEWER("Viewer", "Can view information but cannot create or edit transactions.");

	public static final String ROLE_PREFIX = "ROLE_";

	private final String displayName;
	private final String purpose;

	OrganizationRole(String displayName, String purpose) {
		this.displayName = displayName;
		this.purpose = purpose;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getPurpose() {
		return purpose;
	}

	/**
	 * Returns the Spring Security {@code ROLE_}-prefixed authority name.
	 */
	public String toAuthority() {
		return ROLE_PREFIX + name();
	}

	/**
	 * Parses a raw role string (case-insensitive, optional {@code ROLE_} prefix,
	 * including legacy role names) into an {@link OrganizationRole}.
	 *
	 * @throws IllegalArgumentException if the role is blank or unrecognized
	 */
	public static OrganizationRole fromString(String raw) {
		return fromStringOptional(raw)
				.orElseThrow(() -> new IllegalArgumentException("Unsupported organization role: " + raw));
	}

	/**
	 * Safely parses a raw role string into an {@link OrganizationRole}, mapping legacy role names
	 * where applicable.
	 */
	public static Optional<OrganizationRole> fromStringOptional(String raw) {
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		String normalized = raw.trim().toUpperCase();
		if (normalized.startsWith(ROLE_PREFIX)) {
			normalized = normalized.substring(ROLE_PREFIX.length());
		}
		return switch (normalized) {
			case "ADMINISTRATOR", "CREATOR", "ADVISOR" -> Optional.of(ADMINISTRATOR);
			case "STANDARD" -> Optional.of(STANDARD);
			case "SALES", "INVOICE_ONLY" -> Optional.of(SALES);
			case "PURCHASES" -> Optional.of(PURCHASES);
			case "SALES_AND_PURCHASES" -> Optional.of(SALES_AND_PURCHASES);
			case "DRAFT_SALES_AND_PURCHASES" -> Optional.of(DRAFT_SALES_AND_PURCHASES);
			case "VIEWER", "READ_ONLY", "MEMBER" -> Optional.of(VIEWER);
			default -> Optional.empty();
		};
	}
}
