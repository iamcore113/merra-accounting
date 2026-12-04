package org.merra.config;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.merra.entities.UserAccount;
import org.merra.security.ActiveOrganizationAuthority;
import org.merra.security.OrganizationAuthorityResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Security filter executed inside {@code SecurityFilterChain} after {@link TokenFilter}
 * and before {@code AuthorizationFilter}.
 *
 * <p>
 * Resolves the authenticated user's role within the active organization (from
 * {@code X-Organization-Id} / {@code X-Tenant-Id} or their active workspace state)
 * and attaches the corresponding {@code ROLE_<ORG_ROLE>} authority to the current
 * {@link Authentication}.
 * </p>
 */
@Component("organizationSecurityFilter")
public class OrganizationSecurityFilter extends OncePerRequestFilter {

	public static final String HEADER_ORGANIZATION_ID = "X-Organization-Id";
	public static final String HEADER_TENANT_ID = "X-Tenant-Id";
	public static final String ACTIVE_ORG_AUTHORITY_ATTR = "merra.activeOrganizationAuthority";

	private static final Logger logger = LoggerFactory.getLogger(OrganizationSecurityFilter.class);

	private final ObjectProvider<OrganizationAuthorityResolver> organizationAuthorityResolverProvider;

	public OrganizationSecurityFilter(
			ObjectProvider<OrganizationAuthorityResolver> organizationAuthorityResolverProvider) {
		this.organizationAuthorityResolverProvider = organizationAuthorityResolverProvider;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {

		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		OrganizationAuthorityResolver resolver = organizationAuthorityResolverProvider.getIfAvailable();

		if (resolver != null
				&& authentication != null
				&& authentication.isAuthenticated()
				&& authentication.getPrincipal() instanceof UserAccount user
				&& user.getUserId() != null) {

			UUID requestedOrgId = resolveOrganizationId(request);
			try {
				Optional<ActiveOrganizationAuthority> activeOrgOpt = resolver.resolveForUser(user.getUserId(), requestedOrgId);
				if (activeOrgOpt.isPresent()) {
					ActiveOrganizationAuthority activeOrg = activeOrgOpt.get();
					request.setAttribute(ACTIVE_ORG_AUTHORITY_ATTR, activeOrg);

					Set<GrantedAuthority> enrichedAuthorities = new LinkedHashSet<>(user.getAuthorities());
					enrichedAuthorities.add(new SimpleGrantedAuthority(activeOrg.role().toAuthority()));

					UsernamePasswordAuthenticationToken enrichedAuth = new UsernamePasswordAuthenticationToken(
							authentication.getPrincipal(),
							authentication.getCredentials(),
							enrichedAuthorities);
					enrichedAuth.setDetails(authentication.getDetails());
					SecurityContextHolder.getContext().setAuthentication(enrichedAuth);
				}
			} catch (Exception e) {
				logger.warn("Failed to resolve organization authorities for user {}: {}", user.getEmail(), e.getMessage());
			}
		}

		filterChain.doFilter(request, response);
	}

	private UUID resolveOrganizationId(HttpServletRequest request) {
		String orgHeader = request.getHeader(HEADER_ORGANIZATION_ID);
		if (orgHeader == null || orgHeader.isBlank()) {
			orgHeader = request.getHeader(HEADER_TENANT_ID);
		}
		if (orgHeader != null && !orgHeader.isBlank()) {
			try {
				return UUID.fromString(orgHeader.trim());
			} catch (IllegalArgumentException e) {
				logger.warn("Invalid UUID format in organization header: {}", orgHeader);
			}
		}
		return null;
	}
}
