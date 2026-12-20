package org.merra.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.merra.config.multitenancy.TenantLiquibaseRunner;
import org.merra.entities.UserAccount;
import org.merra.multitenancy.TenantResolver;
import org.merra.repositories.AccountCategoryRepository;
import org.merra.repositories.CountryRepository;
import org.merra.repositories.InvoiceStatusCodeRepository;
import org.merra.repositories.TaxTypeRepository;
import org.merra.repositories.UserAccountRepository;
import org.springframework.beans.factory.annotation.Autowired;

class PostgresIntegrationTest extends AbstractIntegrationTest {

	@Autowired
	private DataSource dataSource;

	@Autowired
	private AccountCategoryRepository accountCategoryRepository;

	@Autowired
	private InvoiceStatusCodeRepository invoiceStatusCodeRepository;

	@Autowired
	private TaxTypeRepository taxTypeRepository;

	@Autowired
	private CountryRepository countryRepository;

	@Autowired
	private UserAccountRepository userAccountRepository;

	@Autowired
	private TenantLiquibaseRunner tenantLiquibaseRunner;

	@Test
	@DisplayName("PostgreSQL container runs Liquibase app schema migrations and seeds reference data")
	void postgresContainerAndLiquibaseAppSchemaAreReady() throws Exception {
		assertThat(POSTGRES.isRunning()).isTrue();

		try (Connection connection = dataSource.getConnection();
				PreparedStatement ps = connection.prepareStatement(
						"SELECT COUNT(*) FROM app.databasechangelog");
				ResultSet rs = ps.executeQuery()) {
			assertThat(rs.next()).isTrue();
			assertThat(rs.getInt(1)).isGreaterThan(0);
		}

		assertThat(accountCategoryRepository.findAll()).hasSizeGreaterThanOrEqualTo(5);
		assertThat(invoiceStatusCodeRepository.findAll()).hasSizeGreaterThanOrEqualTo(6);
		assertThat(taxTypeRepository.findAll()).isNotEmpty();
		assertThat(countryRepository.findAll()).isNotEmpty();
	}

	@Test
	@DisplayName("JPA repository persists and queries UserAccount in PostgreSQL app schema")
	void userAccountRepositoryPersistsAndQueriesInAppSchema() {
		String email = "pg-test-" + UUID.randomUUID() + "@merra.local";
		UserAccount user = new UserAccount(email, "encoded-password");
		user.setFirstName("Postgres");
		user.setLastName("Tester");
		user.setGender("OTHER");
		user.setIsEnabled(true);

		UserAccount saved = userAccountRepository.save(user);
		try {
			assertThat(saved.getUserId()).isNotNull();

			Optional<UserAccount> fetched = userAccountRepository.findUserByEmailIgnoreCase(email.toUpperCase());
			assertThat(fetched).isPresent();
			assertThat(fetched.get().getUserId()).isEqualTo(saved.getUserId());
			assertThat(fetched.get().getFirstName()).isEqualTo("Postgres");
			assertThat(userAccountRepository.existsByEmail(email)).isEqualTo(1);
		} finally {
			userAccountRepository.deleteById(saved.getUserId());
		}
	}

	@Test
	@DisplayName("TenantLiquibaseRunner dynamically provisions and migrates isolated tenant schema")
	void tenantLiquibaseRunnerProvisionsIsolatedTenantSchema() throws Exception {
		UUID organizationId = UUID.randomUUID();
		String tenantSchema = TenantResolver.toSchemaName(organizationId);

		tenantLiquibaseRunner.provisionTenant(organizationId);

		Set<String> tenantTables = new HashSet<>();
		try (Connection connection = dataSource.getConnection();
				PreparedStatement ps = connection.prepareStatement(
						"SELECT table_name FROM information_schema.tables WHERE table_schema = ?")) {
			ps.setString(1, tenantSchema);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					tenantTables.add(rs.getString("table_name"));
				}
			}
		}

		assertThat(tenantTables).contains(
				"databasechangelog",
				"contacts",
				"payment_terms",
				"ledger_account",
				"invoice",
				"line_item",
				"journal",
				"journal_line");
	}
}
