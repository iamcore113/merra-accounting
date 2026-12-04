package org.merra.services;

import java.util.UUID;

import org.merra.dto.PrincipalDetailsResponse;
import org.merra.dto.PrincipalAccountSettings;
import org.merra.entities.UserAccount;
import org.merra.entities.UserAccountSettings;
import org.merra.utilities.RedisKeys;
import org.merra.utilities.SecurityUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class OrganizationUsersService {
	private final UserAccountService userAccountService;
	private final OrganizationService organizationService;
	private final RedisTemplate<String, Object> redisTemplate;

	public OrganizationUsersService(UserAccountService userAccountService, OrganizationService organizationService,
			RedisTemplate<String, Object> redisTemplate) {
		this.userAccountService = userAccountService;
		this.organizationService = organizationService;
		this.redisTemplate = redisTemplate;
	}

	/**
	 * Retrieves the personal details of the currently authenticated user.
	 * The results are cached per user in Redis to improve performance.
	 *
	 * @return a {@linkplain PrincipalDetailsResponse} containing the authenticated
	 *         user's first name, last name, full name, gender, country, and email.
	 * @throws java.util.NoSuchElementException if no authenticated user is found
	 *                                          in the database.
	 */
	public PrincipalDetailsResponse personalDetails() {
		UUID principalUserId = SecurityUtils.getPrincipal(UserAccount.class)
				.map(UserAccount::getUserId)
				.orElse(null);

		PrincipalDetailsResponse principalDto = null;
		if (principalUserId != null) {
			Object cached = redisTemplate.opsForValue().get(RedisKeys.getPrincipalKey(principalUserId));
			if (cached instanceof PrincipalDetailsResponse cachedDto && principalUserId.equals(cachedDto.id())) {
				principalDto = cachedDto;
			}
		}

		if (principalDto == null) {
			UserAccount getPrincipal = userAccountService.getAuthenticatedUser();
			UUID userId = getPrincipal.getUserId();
			UserAccountSettings principalAccountSettings = getPrincipal.getAccountSettings();
			if (principalAccountSettings != null) {
				PrincipalAccountSettings principalAccountSettingsDto = new PrincipalAccountSettings(
						principalAccountSettings.getUserSettingId(),
						principalAccountSettings.getUserAccount().getUserId(),
						principalAccountSettings.getAutoAcceptInvitation(),
						principalAccountSettings.getEmailChange());
				redisTemplate.opsForValue().set(RedisKeys.getPrincipalSettingsKey(userId), principalAccountSettingsDto,
						RedisKeys.CONSTANT_DURATION);
			}
			principalDto = new PrincipalDetailsResponse(
					userId,
					getPrincipal.getFirstName(),
					getPrincipal.getLastName(),
					getPrincipal.getFullName().orElse(getPrincipal.getFirstName() + " " + getPrincipal.getLastName()),
					getPrincipal.getGender(),
					getPrincipal.getCountry() != null ? getPrincipal.getCountry() : "",
					getPrincipal.getEmail(),
					organizationService.getUserOrganizationAffiliation(),
					getPrincipal.isEnabled(),
					getPrincipal.getProfileUrl());

			redisTemplate.opsForValue().set(RedisKeys.getPrincipalKey(userId), principalDto, RedisKeys.CONSTANT_DURATION);
		}
		return principalDto;
	}

	public PrincipalDetailsResponse updatePrincipalDetails(PrincipalDetailsResponse profile) {
		userAccountService.updateUserAccountProfile(profile);
		UUID userId = SecurityUtils.getPrincipal(UserAccount.class)
				.map(UserAccount::getUserId)
				.orElse(profile != null ? profile.id() : null);
		if (userId != null) {
			redisTemplate.delete(RedisKeys.getPrincipalKey(userId));
		}
		return personalDetails();
	}
}
