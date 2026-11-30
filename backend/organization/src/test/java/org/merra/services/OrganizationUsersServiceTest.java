package org.merra.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.merra.dto.PrincipalDetailsResponse;
import org.merra.dto.UserOrganizationAffiliation;
import org.merra.entities.UserAccount;
import org.merra.utilities.RedisKeys;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

class OrganizationUsersServiceTest {

	private UserAccountService userAccountService;
	private OrganizationService organizationService;
	private RedisTemplate<String, Object> redisTemplate;
	private ValueOperations<String, Object> valueOps;
	private OrganizationUsersService service;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		userAccountService = mock(UserAccountService.class);
		organizationService = mock(OrganizationService.class);
		redisTemplate = mock(RedisTemplate.class);
		valueOps = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(organizationService.getUserOrganizationAffiliation())
				.thenReturn(new UserOrganizationAffiliation(0L, List.of()));

		service = new OrganizationUsersService(userAccountService, organizationService, redisTemplate);
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void personalDetailsUsesPerUserRedisKeysSoDifferentUsersDoNotCollide() {
		UUID neilId = UUID.randomUUID();
		UserAccount neil = new UserAccount("neiltemblor113@gmail.com", "secret");
		ReflectionTestUtils.setField(neil, "userId", neilId);
		neil.setFirstName("Neil Brian");
		neil.setLastName("Temblor");
		neil.setGender("male");
		neil.setIsEnabled(true);

		UUID jamesId = UUID.randomUUID();
		UserAccount james = new UserAccount("devneil113@gmail.com", "secret");
		ReflectionTestUtils.setField(james, "userId", jamesId);
		james.setFirstName("James");
		james.setLastName("Heatfield");
		james.setGender("male");
		james.setIsEnabled(true);

		PrincipalDetailsResponse neilCached = new PrincipalDetailsResponse(
				neilId, "Neil Brian", "Temblor", "Neil Brian Temblor", "male", "PH",
				"neiltemblor113@gmail.com", new UserOrganizationAffiliation(0L, List.of()), true, null);

		when(valueOps.get(RedisKeys.getPrincipalKey(neilId))).thenReturn(neilCached);
		when(valueOps.get(RedisKeys.getPrincipalKey(jamesId))).thenReturn(null);
		when(userAccountService.getAuthenticatedUser()).thenReturn(james);

		// Authenticate as James -> must NOT receive Neil's cached profile
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(james, null, james.getAuthorities()));

		PrincipalDetailsResponse jamesResult = service.personalDetails();
		assertEquals(jamesId, jamesResult.id());
		assertEquals("devneil113@gmail.com", jamesResult.email());
		assertEquals("James Heatfield", jamesResult.fullName());
		verify(valueOps).set(eq(RedisKeys.getPrincipalKey(jamesId)), any(PrincipalDetailsResponse.class),
				eq(RedisKeys.CONSTANT_DURATION));

		// Authenticate as Neil -> receives Neil's cached profile
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(neil, null, neil.getAuthorities()));

		PrincipalDetailsResponse neilResult = service.personalDetails();
		assertEquals(neilId, neilResult.id());
		assertEquals("neiltemblor113@gmail.com", neilResult.email());
	}
}
