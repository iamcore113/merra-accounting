package org.merra.services;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.merra.entities.Organization;
import org.merra.entities.OrganizationMembers;
import org.merra.enums.OrganizationRole;
import org.merra.repositories.OrganizationMembersRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.ActiveOrganizationAuthority;
import org.merra.security.OrganizationAuthorityResolver;
import org.merra.utilities.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the authenticated user's active organization role from {@code organization_members}
 * with short-TTL Redis caching.
 */
@Service
public class OrganizationAuthorityResolverImpl implements OrganizationAuthorityResolver {

	private static final Logger logger = LoggerFactory.getLogger(OrganizationAuthorityResolverImpl.class);
	private static final Duration ROLE_CACHE_TTL = Duration.ofMinutes(15);

	private final OrganizationMembersRepository organizationMembersRepository;
	private final UserWorkspaceStateRepository userWorkspaceStateRepository;
	private final RedisTemplate<String, Object> redisTemplate;

	/**
	 * Creates a new {@link OrganizationAuthorityResolverImpl}.
	 *
	 * @param organizationMembersRepository repository used to look up active organization memberships
	 * @param userWorkspaceStateRepository  repository used to resolve the user's current workspace organization
	 * @param redisTemplate                 optional Redis template for caching resolved member roles
	 */
	public OrganizationAuthorityResolverImpl(
			OrganizationMembersRepository organizationMembersRepository,
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			@Autowired(required = false) RedisTemplate<String, Object> redisTemplate) {
		this.organizationMembersRepository = organizationMembersRepository;
		this.userWorkspaceStateRepository = userWorkspaceStateRepository;
		this.redisTemplate = redisTemplate;
	}

	/**
	 * Resolves the active {@link ActiveOrganizationAuthority} for the given user.
	 *
	 * <p>
	 * Uses {@code requestedOrganizationId} when provided, or falls back to the user's
	 * current workspace organization in {@code user_workspace_state}. Checks Redis first
	 * and, on a cache miss, loads the active membership from {@code organization_members},
	 * parses its {@link OrganizationRole}, and caches the result for 15 minutes.
	 * </p>
	 *
	 * @param userId                  the authenticated user's ID
	 * @param requestedOrganizationId optional organization ID from request headers, or {@code null}
	 * @return an {@link Optional} containing the resolved authority, or empty if the user has no
	 *         active organization or membership
	 */
	@Override
	@Transactional(readOnly = true)
	public Optional<ActiveOrganizationAuthority> resolveForUser(UUID userId, UUID requestedOrganizationId) {
		if (userId == null) {
			return Optional.empty();
		}

		UUID targetOrgId = requestedOrganizationId;
		if (targetOrgId == null) {
			targetOrgId = userWorkspaceStateRepository.findByUserId(userId)
					.map(w -> w.getCurrentOrganization())
					.map(Organization::getId)
					.orElse(null);
		}
		if (targetOrgId == null) {
			return Optional.empty();
		}

		String cacheKey = RedisKeys.getOrgMemberRoleKey(userId, targetOrgId);
		Optional<ActiveOrganizationAuthority> cached = readFromCache(cacheKey, targetOrgId);
		if (cached != null) {
			return cached;
		}

		Optional<OrganizationMembers> membershipOpt = organizationMembersRepository
				.findActiveMembership(targetOrgId, userId);
		if (membershipOpt.isEmpty()) {
			return Optional.empty();
		}

		OrganizationMembers membership = membershipOpt.get();
		Optional<OrganizationRole> parsedRole = OrganizationRole.fromStringOptional(membership.getRole());
		if (parsedRole.isEmpty()) {
			logger.warn("Unrecognized role '{}' for user {} in organization {}",
					membership.getRole(), userId, targetOrgId);
			return Optional.empty();
		}

		boolean isCreator = Boolean.TRUE.equals(membership.getIsCreator());
		ActiveOrganizationAuthority authority = new ActiveOrganizationAuthority(
				targetOrgId,
				parsedRole.get(),
				isCreator);
		writeToCache(cacheKey, authority);
		return Optional.of(authority);
	}

	/**
	 * Evicts the cached {@link ActiveOrganizationAuthority} entry for a user in a specific organization.
	 *
	 * <p>
	 * Should be called whenever a member's role is updated or their membership is removed/deactivated
	 * so permission changes take effect immediately.
	 * </p>
	 *
	 * @param userId         the member's user ID
	 * @param organizationId the organization ID
	 */
	public void evictCache(UUID userId, UUID organizationId) {
		if (redisTemplate == null || userId == null || organizationId == null) {
			return;
		}
		try {
			redisTemplate.delete(RedisKeys.getOrgMemberRoleKey(userId, organizationId));
		} catch (Exception e) {
			logger.warn("Failed to evict cached org member role for user {} in org {}: {}",
					userId, organizationId, e.getMessage());
		}
	}

	/**
	 * Attempts to read and deserialize a cached organization authority from Redis.
	 *
	 * <p>
	 * Values are stored as {@code "<ROLE>:<isCreator>"} strings. Failures are logged and treated
	 * as a cache miss so database resolution remains unaffected.
	 * </p>
	 *
	 * @param cacheKey the Redis key for the user-organization pair
	 * @param orgId    the target organization ID
	 * @return an {@link Optional} containing the cached authority on a cache hit, or {@code null} on a miss
	 */
	private Optional<ActiveOrganizationAuthority> readFromCache(String cacheKey, UUID orgId) {
		if (redisTemplate == null) {
			return null;
		}
		try {
			Object raw = redisTemplate.opsForValue().get(cacheKey);
			if (raw instanceof String encoded && encoded.contains(":")) {
				String[] parts = encoded.split(":", 2);
				Optional<OrganizationRole> role = OrganizationRole.fromStringOptional(parts[0]);
				if (role.isPresent()) {
					return Optional.of(new ActiveOrganizationAuthority(
							orgId, role.get(), Boolean.parseBoolean(parts[1])));
				}
			}
		} catch (Exception e) {
			logger.warn("Redis read failed for key '{}': {}", cacheKey, e.getMessage());
		}
		return null;
	}

	/**
	 * Stores the resolved {@link ActiveOrganizationAuthority} in Redis as a {@code "<ROLE>:<isCreator>"}
	 * string with a 15-minute TTL.
	 *
	 * @param cacheKey  the Redis key for the user-organization pair
	 * @param authority the resolved organization authority to cache
	 */
	private void writeToCache(String cacheKey, ActiveOrganizationAuthority authority) {
		if (redisTemplate == null) {
			return;
		}
		try {
			String encoded = authority.role().name() + ":" + authority.isCreator();
			redisTemplate.opsForValue().set(cacheKey, encoded, ROLE_CACHE_TTL);
		} catch (Exception e) {
			logger.warn("Redis write failed for key '{}': {}", cacheKey, e.getMessage());
		}
	}
}
