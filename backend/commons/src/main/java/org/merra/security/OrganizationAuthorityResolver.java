package org.merra.security;

import java.util.Optional;
import java.util.UUID;

/**
 * SPI implemented by the organization module to resolve the authenticated user's active
 * organization membership and role without introducing a compile-time dependency from
 * {@code auth} to {@code organization}.
 */
public interface OrganizationAuthorityResolver {

	/**
	 * Resolves the user's active membership role for {@code requestedOrganizationId}, or for their
	 * current workspace organization when {@code requestedOrganizationId} is {@code null}.
	 *
	 * @param userId                  authenticated user ID
	 * @param requestedOrganizationId explicit organization ID from request header, or {@code null}
	 * @return active organization authority if the user is an active member, otherwise empty
	 */
	Optional<ActiveOrganizationAuthority> resolveForUser(UUID userId, UUID requestedOrganizationId);
}
