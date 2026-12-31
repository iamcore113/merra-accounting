package org.merra.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.merra.config.JwtUtils;
import org.merra.multitenancy.TenantInfo;
import org.merra.service.TokenBlacklistService;
import org.merra.utilities.RedisKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;

class RedisIntegrationTest extends AbstractIntegrationTest {

	@Autowired
	private RedisConnectionFactory redisConnectionFactory;

	@Autowired
	private RedisTemplate<String, Object> redisTemplate;

	@Autowired
	private JwtUtils jwtUtils;

	@Autowired
	private TokenBlacklistService tokenBlacklistService;

	@Test
	@DisplayName("Redis Stack container accepts authenticated connections and exposes Stack modules")
	void redisContainerAcceptsAuthenticatedPingAndLoadsStackModules() {
		assertThat(REDIS.isRunning()).isTrue();

		try (RedisConnection connection = redisConnectionFactory.getConnection()) {
			assertThat(connection.ping()).isEqualTo("PONG");
			Properties modulesInfo = connection.serverCommands().info("modules");
			assertThat(modulesInfo).isNotNull();
			assertThat(modulesInfo.toString().toLowerCase()).containsAnyOf("search", "rejson");
		}
	}

	@Test
	@DisplayName("RedisTemplate serializes JSON values, preserves startup caches, and enforces TTL")
	void redisTemplateSerializesJsonAndHonorsTtl() {
		// Verify startup seed written by InitConfig
		Object seededCategories = redisTemplate.opsForValue().get(RedisKeys.ACCOUNT_CATEGORIES);
		assertThat(seededCategories).isNotNull();

		String testKey = "test:redis:json:" + UUID.randomUUID();
		Map<String, Object> payload = new HashMap<>(Map.of("module", "accounting", "entries", 42, "balanced", true));

		redisTemplate.opsForValue().set(testKey, payload, Duration.ofSeconds(60));
		try {
			Object cached = redisTemplate.opsForValue().get(testKey);
			assertThat(cached).isInstanceOf(Map.class);
			@SuppressWarnings("unchecked")
			Map<String, Object> cachedMap = (Map<String, Object>) cached;
			assertThat(cachedMap)
					.containsEntry("module", "accounting")
					.containsEntry("entries", 42)
					.containsEntry("balanced", true);

			String tenantKey = "test:redis:tenant:" + UUID.randomUUID();
			TenantInfo tenantInfo = new TenantInfo("tenant_0123456789abcdef0123456789abcdef", "ACTIVE_ACCOUNT");
			redisTemplate.opsForValue().set(tenantKey, tenantInfo, Duration.ofSeconds(60));
			try {
				Object cachedTenant = redisTemplate.opsForValue().get(tenantKey);
				assertThat(cachedTenant).isInstanceOf(TenantInfo.class);
				assertThat(((TenantInfo) cachedTenant).schemaName()).isEqualTo(tenantInfo.schemaName());
			} finally {
				redisTemplate.delete(tenantKey);
			}

			Long ttlSeconds = redisTemplate.getExpire(testKey, TimeUnit.SECONDS);
			assertThat(ttlSeconds).isNotNull().isPositive().isLessThanOrEqualTo(60L);
		} finally {
			redisTemplate.delete(testKey);
		}
	}

	@Test
	@DisplayName("TokenBlacklistService stores and detects blacklisted JWT tokens in Redis with TTL")
	void tokenBlacklistServiceBlacklistsValidJwtInRedis() {
		String subject = "redis-jwt-" + UUID.randomUUID() + "@merra.local";
		String token = jwtUtils.generateToken(subject, Map.of("role", "ROLE_IDLE"), 120_000L, false);
		String blacklistKey = RedisKeys.getBlacklistKey(token);

		try {
			assertThat(tokenBlacklistService.isBlacklisted(token)).isFalse();

			tokenBlacklistService.blacklistToken(token);

			assertThat(tokenBlacklistService.isBlacklisted(token)).isTrue();
			Long ttlMs = redisTemplate.getExpire(blacklistKey, TimeUnit.MILLISECONDS);
			assertThat(ttlMs).isNotNull().isPositive();
		} finally {
			redisTemplate.delete(blacklistKey);
		}
	}
}
