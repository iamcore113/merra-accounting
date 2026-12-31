package org.merra.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.merra.dto.ContactImportCommitRequest;
import org.merra.dto.ContactImportCommitResponse;
import org.merra.dto.ContactImportDuplicateStrategy;
import org.merra.dto.ContactImportPreviewRequest;
import org.merra.dto.ContactImportPreviewResponse;
import org.merra.dto.ContactImportRowCandidate;
import org.merra.entities.Contact;
import org.merra.entities.Organization;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.OrganizationAccessGuard;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class ContactImportServiceTest {

	@Mock
	private UserWorkspaceStateRepository userWorkspaceStateRepository;

	@Mock
	private ContactRepository contactRepository;

	@Mock
	private OrganizationAccessGuard organizationAccessGuard;

	private ContactImportService service;
	private Organization org;
	private UUID orgId;

	@BeforeEach
	void setUp() throws Exception {
		service = new ContactImportService(
				userWorkspaceStateRepository,
				contactRepository,
				new SpreadsheetContactParser(),
				organizationAccessGuard);

		org = new Organization();
		orgId = UUID.randomUUID();
		Field idField = Organization.class.getDeclaredField("id");
		idField.setAccessible(true);
		idField.set(org, orgId);

		lenient().when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(org));
		lenient().when(contactRepository.findAccountNumbersLowerByOrganizationId(orgId)).thenReturn(List.of("cust-9999"));
		lenient().when(contactRepository.findNamesLowerByOrganizationId(orgId)).thenReturn(List.of("existing org co"));
		lenient().when(contactRepository.findAllNamesLower()).thenReturn(List.of("existing org co", "other org co"));
	}

	@Test
	void previewNormalizesFieldsAndFlagsDuplicatesAndErrors() {
		List<ContactImportRowCandidate> rows = List.of(
				// Valid customer with name derived from first/last and auto-prefixed account number
				new ContactImportRowCandidate(2, null, "Jane", "Doe", "jane@acme.com", "cc@acme.com",
						"1001", "customer", null, null, "US123", "REG-1", null, "false"),
				// Valid dual contact via Partner alias
				new ContactImportRowCandidate(3, "Dual Partner", null, null, "dual@p.com", null,
						"SUP-2002", "partner", null, null, null, null, "archived", null),
				// Duplicate in current org
				new ContactImportRowCandidate(4, "Existing Org Co", null, null, "dup@org.com", null,
						null, "supplier", null, null, null, null, null, null),
				// Duplicate globally (another org)
				new ContactImportRowCandidate(5, "Other Org Co", null, null, "dup@other.com", null,
						null, "customer", null, null, null, null, null, null),
				// Invalid email & relationship
				new ContactImportRowCandidate(6, "Bad Row", null, null, "not-an-email", "bad-cc",
						null, "unknown", null, null, null, null, null, null),
				// Duplicate account number in DB
				new ContactImportRowCandidate(7, "Dup Account Co", null, null, "ok@co.com", null,
						"9999", "customer", null, null, null, null, null, null),
				// Duplicate name inside same batch
				new ContactImportRowCandidate(8, "Dual Partner", null, null, "dup2@p.com", null,
						null, "supplier", null, null, null, null, null, null)
		);

		ContactImportPreviewResponse preview = service.preview(new ContactImportPreviewRequest(
				rows, true, false, "ACTIVE", ContactImportDuplicateStrategy.SKIP));

		assertThat(preview.totalRows()).isEqualTo(7);
		assertThat(preview.readyCount()).isEqualTo(2);
		assertThat(preview.warningCount()).isEqualTo(1); // row 2 name derived warning
		assertThat(preview.duplicateCount()).isEqualTo(4); // rows 4, 5, 7, 8
		assertThat(preview.errorCount()).isEqualTo(1); // row 6

		assertThat(preview.rows().get(0).name()).isEqualTo("Jane Doe");
		assertThat(preview.rows().get(0).accountNumber()).isEqualTo("CUST-1001");
		assertThat(preview.rows().get(0).ccEmail()).isEqualTo("cc@acme.com");
		assertThat(preview.rows().get(0).selectable()).isTrue();

		assertThat(preview.rows().get(1).accountNumber()).isEqualTo("BOTH-2002");
		assertThat(preview.rows().get(1).contactStatus()).isEqualTo("ARCHIVED");
		assertThat(preview.rows().get(1).relationshipLabel()).isEqualTo("Both");

		assertThat(preview.rows().get(2).status()).isEqualTo("DUPLICATE");
		assertThat(preview.rows().get(2).warnings().get(0)).contains("this organization");

		assertThat(preview.rows().get(3).status()).isEqualTo("DUPLICATE");
		assertThat(preview.rows().get(3).warnings().get(0)).contains("globally");

		assertThat(preview.rows().get(4).status()).isEqualTo("ERROR");
		assertThat(preview.rows().get(4).errors()).hasSize(3); // email, ccEmail, contact type

		assertThat(preview.rows().get(5).status()).isEqualTo("DUPLICATE");
		assertThat(preview.rows().get(5).duplicateFields()).containsExactly("accountNumber");

		assertThat(preview.rows().get(6).status()).isEqualTo("DUPLICATE");
		assertThat(preview.rows().get(6).warnings().get(0)).contains("row 3");
	}

	@Test
	void previewFlagsPermissionErrorsPerRow() {
		doThrow(new AccessDeniedException("Insufficient privileges to manage supplier contacts."))
				.when(organizationAccessGuard).checkContactWrite(false, true);

		ContactImportPreviewResponse preview = service.preview(new ContactImportPreviewRequest(
				List.of(new ContactImportRowCandidate(2, "Blocked Supplier", null, null, null, null,
						null, "supplier", null, null, null, null, null, null)),
				true, false, "ACTIVE", ContactImportDuplicateStrategy.SKIP));

		assertThat(preview.errorCount()).isEqualTo(1);
		assertThat(preview.rows().get(0).selectable()).isFalse();
		assertThat(preview.rows().get(0).errors()).contains("Insufficient privileges to manage supplier contacts.");
	}

	@Test
	void commitSavesValidRowsAndSkipsDuplicates() {
		when(contactRepository.saveAll(anyList())).thenAnswer(invocation -> {
			List<Contact> list = invocation.getArgument(0);
			Field idField = Contact.class.getDeclaredField("id");
			idField.setAccessible(true);
			for (Contact c : list) {
				idField.set(c, UUID.randomUUID());
			}
			return list;
		});

		ContactImportCommitResponse res = service.commit(new ContactImportCommitRequest(
				List.of(
						new ContactImportRowCandidate(2, "Fresh Customer", "John", "Lee", "john@fresh.com", "cc@fresh.com",
								"1234", "customer", null, null, "TX-1", "CN-1", "ACTIVE", "false"),
						new ContactImportRowCandidate(3, "Existing Org Co", null, null, null, null,
								null, "customer", null, null, null, null, null, null)
				),
				true, false, "ACTIVE", ContactImportDuplicateStrategy.SKIP));

		assertThat(res.importedCount()).isEqualTo(1);
		assertThat(res.skippedCount()).isEqualTo(1);
		assertThat(res.failedCount()).isEqualTo(0);
		assertThat(res.results().get(0).outcome()).isEqualTo("IMPORTED");
		assertThat(res.results().get(0).contactId()).isNotNull();
		assertThat(res.results().get(1).outcome()).isEqualTo("SKIPPED");
	}

	@Test
	void commitThrowsInFailStrategyWhenDuplicatesExist() {
		assertThatThrownBy(() -> service.commit(new ContactImportCommitRequest(
				List.of(new ContactImportRowCandidate(2, "Existing Org Co", null, null, null, null,
						null, "customer", null, null, null, null, null, null)),
				true, false, "ACTIVE", ContactImportDuplicateStrategy.FAIL)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Import cancelled");
	}
}
