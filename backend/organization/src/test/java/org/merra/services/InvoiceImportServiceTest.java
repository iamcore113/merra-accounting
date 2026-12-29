package org.merra.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.merra.dto.CreateInvoiceRequest;
import org.merra.dto.InvoiceImportCommitRequest;
import org.merra.dto.InvoiceImportCommitResponse;
import org.merra.dto.InvoiceImportDuplicateStrategy;
import org.merra.dto.InvoiceImportParseResponse;
import org.merra.dto.InvoiceImportPreviewRequest;
import org.merra.dto.InvoiceImportPreviewResponse;
import org.merra.dto.InvoiceImportRowCandidate;
import org.merra.entities.Account;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceType;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.repositories.AccountRepository;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.InvoiceTypeRepository;
import org.merra.repositories.LineItemRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.repositories.projections.ContactsByOrganizationSelection;
import org.merra.security.OrganizationAccessGuard;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class InvoiceImportServiceTest {

	@Mock
	private UserWorkspaceStateRepository userWorkspaceStateRepository;
	@Mock
	private ContactRepository contactRepository;
	@Mock
	private AccountRepository accountRepository;
	@Mock
	private InvoiceRepository invoiceRepository;
	@Mock
	private InvoiceTypeRepository invoiceTypeRepository;
	@Mock
	private InvoiceService invoiceService;
	@Mock
	private OrganizationAccessGuard organizationAccessGuard;
	@Mock
	private LineItemRepository lineItemRepository;

	private InvoiceImportService service;
	private Organization org;
	private UUID orgId;
	private UUID customerId;
	private UUID supplierId;
	private UUID customerTypeId;
	private UUID supplierTypeId;

	@BeforeEach
	void setUp() throws Exception {
		service = new InvoiceImportService(
				userWorkspaceStateRepository,
				contactRepository,
				accountRepository,
				invoiceRepository,
				invoiceTypeRepository,
				invoiceService,
				new SpreadsheetInvoiceParser(),
				organizationAccessGuard,
				lineItemRepository);

		org = new Organization();
		orgId = UUID.randomUUID();
		Field idField = Organization.class.getDeclaredField("id");
		idField.setAccessible(true);
		idField.set(org, orgId);

		lenient().when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(org));

		customerId = UUID.randomUUID();
		supplierId = UUID.randomUUID();
		ContactsByOrganizationSelection customerContact = mock(ContactsByOrganizationSelection.class);
		lenient().when(customerContact.getId()).thenReturn(customerId);
		lenient().when(customerContact.getName()).thenReturn("Acme Corp");
		lenient().when(customerContact.getAccountNumber()).thenReturn("CUST-100");
		lenient().when(customerContact.getIsCustomer()).thenReturn(true);
		lenient().when(customerContact.getIsSupplier()).thenReturn(false);

		ContactsByOrganizationSelection supplierContact = mock(ContactsByOrganizationSelection.class);
		lenient().when(supplierContact.getId()).thenReturn(supplierId);
		lenient().when(supplierContact.getName()).thenReturn("Office Depot");
		lenient().when(supplierContact.getAccountNumber()).thenReturn("SUP-200");
		lenient().when(supplierContact.getIsCustomer()).thenReturn(false);
		lenient().when(supplierContact.getIsSupplier()).thenReturn(true);

		lenient().when(contactRepository.findContactsByOrganizationId(orgId))
				.thenReturn(List.of(customerContact, supplierContact));

		Account salesAccount = new Account();
		salesAccount.setCode("200");
		Account expenseAccount = new Account();
		expenseAccount.setCode("400");
		lenient().when(accountRepository.findAccountByOrganizationId(orgId))
				.thenReturn(Set.of(salesAccount, expenseAccount));

		Invoice existing = new Invoice();
		existing.setInvoiceNumber("INV-EXISTS");
		lenient().when(invoiceRepository.findAllByOrganizationId(orgId)).thenReturn(List.of(existing));

		customerTypeId = UUID.randomUUID();
		InvoiceType customerType = mock(InvoiceType.class);
		lenient().when(customerType.getId()).thenReturn(customerTypeId);
		lenient().when(customerType.getType()).thenReturn("CUSTOMER_INVOICE");

		supplierTypeId = UUID.randomUUID();
		InvoiceType supplierType = mock(InvoiceType.class);
		lenient().when(supplierType.getId()).thenReturn(supplierTypeId);
		lenient().when(supplierType.getType()).thenReturn("SUPPLIER_INVOICE");

		lenient().when(invoiceTypeRepository.findAll()).thenReturn(List.of(customerType, supplierType));
		lenient().when(lineItemRepository.findAllByOrganizationIdOrderByNameAsc(orgId)).thenReturn(List.of());
		lenient().when(lineItemRepository.save(any(LineItem.class))).thenAnswer(inv -> {
			LineItem li = inv.getArgument(0);
			li.setId(UUID.randomUUID());
			return li;
		});
	}

	@Test
	void parseCsvAndTemplateWorkbookSucceed() {
		String csv = "Invoice Type,Invoice Number,Contact Name,Description,Quantity,Unit Price,Account Code\n"
				+ "CUSTOMER,INV-2026-01,Acme Corp,Consulting,2,150.00,200\n";
		MockMultipartFile file = new MockMultipartFile("file", "invoices.csv", "text/csv", csv.getBytes());

		InvoiceImportParseResponse parsed = service.parseFile(file, null, 1);
		assertThat(parsed.totalRows()).isEqualTo(1);
		assertThat(parsed.suggestedMappings()).containsKeys("invoiceType", "invoiceNumber", "contact", "description", "unitAmount", "accountCode");

		byte[] template = service.downloadTemplate();
		assertThat(template.length).isGreaterThan(100);
	}

	@Test
	void previewFlagsDuplicatesAndInvalidContactTypes() {
		String today = LocalDate.now().toString();
		String due = LocalDate.now().plusDays(14).toString();

		List<InvoiceImportRowCandidate> rows = List.of(
				new InvoiceImportRowCandidate(2, "CUSTOMER", "INV-NEW-1", "Acme Corp", today, due, "DRAFT",
						"EXCLUSIVE", "Web Dev", "2", "100.00", "200", "", "0", "PO-1", ""),
				new InvoiceImportRowCandidate(3, "CUSTOMER", "INV-EXISTS", "Acme Corp", today, due, "DRAFT",
						"EXCLUSIVE", "Duplicate", "1", "50.00", "200", "", "0", "", ""),
				new InvoiceImportRowCandidate(4, "SUPPLIER", "BILL-1", "Acme Corp", today, due, "DRAFT",
						"EXCLUSIVE", "Wrong contact role", "1", "50.00", "400", "", "0", "", ""));

		InvoiceImportPreviewResponse preview = service.preview(
				new InvoiceImportPreviewRequest(rows, null, "DRAFT", "EXCLUSIVE", null, InvoiceImportDuplicateStrategy.SKIP));

		assertThat(preview.readyCount()).isEqualTo(1);
		assertThat(preview.duplicateCount()).isEqualTo(1);
		assertThat(preview.errorCount()).isEqualTo(1);
		assertThat(preview.rows().get(2).errors()).anyMatch(e -> e.contains("not marked as a Supplier"));
	}

	@Test
	void commitGroupsMultiLineInvoicesAndCreatesBothCustomerAndSupplierInvoices() {
		String today = LocalDate.now().toString();
		String due = LocalDate.now().plusDays(30).toString();

		List<InvoiceImportRowCandidate> rows = List.of(
				new InvoiceImportRowCandidate(2, "CUSTOMER", "INV-MULTI-1", "Acme Corp", today, due, "DRAFT",
						"EXCLUSIVE", "Line 1", "1", "100.00", "200", "", "0", "REF-1", ""),
				new InvoiceImportRowCandidate(3, "CUSTOMER", "INV-MULTI-1", "Acme Corp", today, due, "DRAFT",
						"EXCLUSIVE", "Line 2", "2", "50.00", "200", "", "0", "REF-1", ""),
				new InvoiceImportRowCandidate(4, "SUPPLIER", "BILL-500", "Office Depot", today, due, "DRAFT",
						"EXCLUSIVE", "Paper", "3", "25.00", "400", "", "0", "BILL-REF", ""));

		InvoiceImportCommitResponse result = service.commit(
				new InvoiceImportCommitRequest(rows, null, "DRAFT", "EXCLUSIVE", null, InvoiceImportDuplicateStrategy.SKIP));

		assertThat(result.importedCount()).isEqualTo(3);
		assertThat(result.skippedCount()).isZero();
		assertThat(result.failedCount()).isZero();

		ArgumentCaptor<CreateInvoiceRequest> captor = ArgumentCaptor.forClass(CreateInvoiceRequest.class);
		verify(invoiceService, times(2)).createNewInvoiceObject(captor.capture());

		List<CreateInvoiceRequest> created = captor.getAllValues();
		assertThat(created.get(0).invoiceType()).isEqualTo(customerTypeId);
		assertThat(created.get(0).lineItems()).hasSize(2);
		assertThat(created.get(0).lineItems()).allMatch(li -> li.lineItemId() != null);
		assertThat(created.get(1).invoiceType()).isEqualTo(supplierTypeId);
		assertThat(created.get(1).lineItems()).hasSize(1);
		assertThat(created.get(1).lineItems().get(0).lineItemId()).isNotNull();
	}

	@Test
	void commitWithFailStrategyThrowsWhenDuplicatesPresent() {
		String today = LocalDate.now().toString();
		String due = LocalDate.now().plusDays(30).toString();

		List<InvoiceImportRowCandidate> rows = List.of(
				new InvoiceImportRowCandidate(2, "CUSTOMER", "INV-EXISTS", "Acme Corp", today, due, "DRAFT",
						"EXCLUSIVE", "Dup", "1", "50.00", "200", "", "0", "", ""));

		assertThatThrownBy(() -> service.commit(
				new InvoiceImportCommitRequest(rows, null, "DRAFT", "EXCLUSIVE", null, InvoiceImportDuplicateStrategy.FAIL)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Import cancelled");
	}
}
