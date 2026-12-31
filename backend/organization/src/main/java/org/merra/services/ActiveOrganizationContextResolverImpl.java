package org.merra.services;

import java.util.Optional;
import java.util.UUID;

import org.merra.entities.Organization;
import org.merra.multitenancy.ActiveOrganizationContextResolver;
import org.merra.repositories.OrganizationMembersRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the active organization for a user and verifies active membership.
 */
@Service
public class ActiveOrganizationContextResolverImpl implements ActiveOrganizationContextResolver {

    private final UserWorkspaceStateRepository userWorkspaceStateRepository;
    private final OrganizationMembersRepository organizationMembersRepository;

    public ActiveOrganizationContextResolverImpl(
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            OrganizationMembersRepository organizationMembersRepository) {
        this.userWorkspaceStateRepository = userWorkspaceStateRepository;
        this.organizationMembersRepository = organizationMembersRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> resolveActiveOrganizationId(UUID userId, UUID requestedOrganizationId) {
        if (userId == null) {
            return Optional.empty();
        }
        UUID orgId = requestedOrganizationId;
        if (orgId == null) {
            orgId = userWorkspaceStateRepository.findByUserId(userId)
                    .map(w -> w.getCurrentOrganization())
                    .map(Organization::getId)
                    .orElse(null);
        }
        if (orgId == null) {
            return Optional.empty();
        }
        return isActiveMember(userId, orgId) ? Optional.of(orgId) : Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActiveMember(UUID userId, UUID organizationId) {
        if (userId == null || organizationId == null) {
            return false;
        }
        return organizationMembersRepository.isUserMemberOfOrganization(organizationId, userId);
    }
}
