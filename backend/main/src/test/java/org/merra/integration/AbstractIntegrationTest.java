package org.merra.integration;

import java.time.Duration;

import org.merra.Main;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared singleton Testcontainers harness for Spring Boot integration tests.
 *
 * <p>Starts PostgreSQL 17, Redis Stack, and SeaweedFS ({@code weed mini}) in
 * parallel once per test JVM so all extending test classes reuse a single
 * cached Spring {@link org.springframework.context.ApplicationContext}.
 */
@SpringBootTest(classes = Main.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

	protected static final String REDIS_PASSWORD = "merra_test_redis_pwd";
	protected static final String S3_ACCESS_KEY = "minioadmin";
	protected static final String S3_SECRET_KEY = "minioadmin";
	protected static final int REDIS_PORT = 6379;
	protected static final int SEAWEED_S3_PORT = 8333;
	protected static final int SEAWEED_MASTER_PORT = 9333;

	protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse("postgres:17-alpine"))
			.withDatabaseName("merra_accounting_test")
			.withUsername("merra_test")
			.withPassword("merra_test_pwd");

	protected static final GenericContainer<?> REDIS = new GenericContainer<>(
			DockerImageName.parse("redis/redis-stack:latest"))
			.withExposedPorts(REDIS_PORT)
			.withEnv("REDIS_ARGS", "--requirepass " + REDIS_PASSWORD)
			.waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1))
			.withStartupTimeout(Duration.ofSeconds(60));

	protected static final GenericContainer<?> SEAWEEDFS = new GenericContainer<>(
			DockerImageName.parse("chrislusf/seaweedfs:latest"))
			.withCommand("mini", "-dir=/data")
			.withExposedPorts(SEAWEED_S3_PORT, SEAWEED_MASTER_PORT)
			.withEnv("AWS_ACCESS_KEY_ID", S3_ACCESS_KEY)
			.withEnv("AWS_SECRET_ACCESS_KEY", S3_SECRET_KEY)
			.waitingFor(new WaitAllStrategy()
					.withStrategy(Wait.forHttp("/cluster/status").forPort(SEAWEED_MASTER_PORT).forStatusCode(200))
					.withStrategy(Wait.forHttp("/").forPort(SEAWEED_S3_PORT)
							.forStatusCodeMatching(code -> code == 200 || code == 403))
					.withStartupTimeout(Duration.ofSeconds(60)));

	private static synchronized void ensureContainersStarted() {
		if (!POSTGRES.isRunning() || !REDIS.isRunning() || !SEAWEEDFS.isRunning()) {
			Startables.deepStart(POSTGRES, REDIS, SEAWEEDFS).join();
		}
	}

	@DynamicPropertySource
	static void registerContainerProperties(DynamicPropertyRegistry registry) {
		ensureContainersStarted();

		// PostgreSQL + Liquibase (application.properties defines explicit spring.liquibase.* properties)
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("spring.liquibase.url", POSTGRES::getJdbcUrl);
		registry.add("spring.liquibase.user", POSTGRES::getUsername);
		registry.add("spring.liquibase.password", POSTGRES::getPassword);

		// Redis Stack
		registry.add("spring.data.redis.host", REDIS::getHost);
		registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(REDIS_PORT));
		registry.add("spring.data.redis.password", () -> REDIS_PASSWORD);
		registry.add("spring.data.redis.ssl.enabled", () -> "false");

		// SeaweedFS S3 Gateway
		registry.add("spring.cloud.aws.s3.endpoint",
				() -> "http://" + SEAWEEDFS.getHost() + ":" + SEAWEEDFS.getMappedPort(SEAWEED_S3_PORT));
		registry.add("spring.cloud.aws.credentials.access-key", () -> S3_ACCESS_KEY);
		registry.add("spring.cloud.aws.credentials.secret-key", () -> S3_SECRET_KEY);
		registry.add("spring.cloud.aws.region.static", () -> "us-east-1");
		registry.add("spring.cloud.aws.s3.path-style-access-enabled", () -> "true");
	}
}
