package org.merra.multitenancy;

import java.util.Optional;
import java.util.UUID;

/**
 * Resolves the active organization ID for a user only if they are an active member of it.
 */
public interface ActiveOrganizationContextResolver {

    Optional<UUID> resolveActiveOrganizationId(UUID userId, UUID requestedOrganizationId);

    boolean isActiveMember(UUID userId, UUID organizationId);
}
