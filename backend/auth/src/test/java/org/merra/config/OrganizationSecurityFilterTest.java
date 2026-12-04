package org.merra.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.merra.entities.UserAccount;
import org.merra.enums.OrganizationRole;
import org.merra.security.ActiveOrganizationAuthority;
import org.merra.security.OrganizationAuthorityResolver;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

class OrganizationSecurityFilterTest {

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void filterSwitchesActiveOrganizationAuthorityPerRequestHeader() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID orgA = UUID.randomUUID();
		UUID orgB = UUID.randomUUID();

		UserAccount user = new UserAccount("multi@merra.example", "secret");
		ReflectionTestUtils.setField(user, "userId", userId);
		user.setRoles("USER");

		OrganizationAuthorityResolver resolver = mock(OrganizationAuthorityResolver.class);
		when(resolver.resolveForUser(userId, orgA))
				.thenReturn(Optional.of(new ActiveOrganizationAuthority(orgA, OrganizationRole.ADMINISTRATOR, true)));
		when(resolver.resolveForUser(userId, orgB))
				.thenReturn(Optional.of(new ActiveOrganizationAuthority(orgB, OrganizationRole.VIEWER, false)));

		StaticListableBeanFactory bf = new StaticListableBeanFactory();
		bf.addBean("resolver", resolver);
		OrganizationSecurityFilter filter = new OrganizationSecurityFilter(
				bf.getBeanProvider(OrganizationAuthorityResolver.class));

		// Request 1 targeting Org A -> ROLE_ADMINISTRATOR + ROLE_USER
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
		MockHttpServletRequest reqA = new MockHttpServletRequest();
		reqA.addHeader(OrganizationSecurityFilter.HEADER_ORGANIZATION_ID, orgA.toString());
		filter.doFilter(reqA, new MockHttpServletResponse(), new MockFilterChain());

		Authentication authA = SecurityContextHolder.getContext().getAuthentication();
		Set<String> authsA = authA.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
		assertEquals(Set.of("ROLE_USER", "ROLE_ADMINISTRATOR"), authsA);

		// Request 2 targeting Org B -> ROLE_VIEWER + ROLE_USER
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
		MockHttpServletRequest reqB = new MockHttpServletRequest();
		reqB.addHeader(OrganizationSecurityFilter.HEADER_ORGANIZATION_ID, orgB.toString());
		filter.doFilter(reqB, new MockHttpServletResponse(), new MockFilterChain());

		Authentication authB = SecurityContextHolder.getContext().getAuthentication();
		Set<String> authsB = authB.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
		assertEquals(Set.of("ROLE_USER", "ROLE_VIEWER"), authsB);
		assertTrue(reqB.getAttribute(OrganizationSecurityFilter.ACTIVE_ORG_AUTHORITY_ATTR) instanceof ActiveOrganizationAuthority);
	}
}
