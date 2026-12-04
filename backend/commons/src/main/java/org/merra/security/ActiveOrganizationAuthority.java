package org.merra.security;

import java.util.UUID;

import org.merra.enums.OrganizationRole;

/**
 * Resolved organization membership role and ownership metadata for an authenticated user's
 * active organization request context.
 */
public record ActiveOrganizationAuthority(
		UUID organizationId,
		OrganizationRole role,
		boolean isCreator) {
}
