package org.merra.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.merra.dto.CreateInvoiceRequest;
import org.merra.dto.InvoiceDetailResponse;
import org.merra.entities.Contact;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceType;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.entities.embedded.InvoiceLineItemEmb;
import org.merra.repositories.AccountRepository;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.InvoiceStatusCodeRepository;
import org.merra.repositories.InvoiceTypeRepository;
import org.merra.repositories.LineAmountTypeRepository;
import org.merra.repositories.LineItemRepository;
import org.merra.repositories.TaxRateRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.repositories.projections.AccountLookup;
import org.merra.security.OrganizationAccessGuard;
import org.merra.utilities.InvoiceConstants;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceLineItemTest {

	static {
		@SuppressWarnings("unused")
		Class<?> preload = AccountLookup.class;
	}

	@Mock
	private InvoiceRepository invoiceRepository;
	@Mock
	private ContactRepository contactRepository;
	@Mock
	private UserWorkspaceStateRepository userWorkspaceStateRepository;
	@Mock
	private JournalService journalService;
	@Mock
	private AccountRepository accountRepository;
	@Mock
	private TaxRateRepository taxRateRepository;
	@Mock
	private InvoiceTypeRepository invoiceTypeRepository;
	@Mock
	private InvoiceStatusCodeRepository invoiceStatusCodeRepository;
	@Mock
	private LineAmountTypeRepository lineAmountTypeRepository;
	@Mock
	private RedisTemplate<String, Object> redisTemplate;
	@Mock
	private NetworkKeyService networkKeyService;
	@Mock
	private OrganizationAccessGuard organizationAccessGuard;
	@Mock
	private LineItemRepository lineItemRepository;

	@Captor
	private ArgumentCaptor<Invoice> invoiceCaptor;

	private InvoiceService invoiceService;
	private Organization organization;
	private UUID orgId;
	private UUID invoiceTypeId;
	private UUID contactId;
	private InvoiceType customerInvoiceType;
	private Contact customerContact;

	@BeforeEach
	void setUp() {
		invoiceService = new InvoiceService(
				invoiceRepository,
				contactRepository,
				userWorkspaceStateRepository,
				journalService,
				accountRepository,
				taxRateRepository,
				invoiceTypeRepository,
				invoiceStatusCodeRepository,
				lineAmountTypeRepository,
				redisTemplate,
				networkKeyService,
				organizationAccessGuard,
				lineItemRepository);

		orgId = UUID.randomUUID();
		organization = new Organization();
		organization.setId(orgId);
		organization.setDisplayName("Merra Test Corp");

		invoiceTypeId = UUID.randomUUID();
		customerInvoiceType = new InvoiceType(InvoiceConstants.INVOICE_TYPE_CUSTOMER_INVOICE);

		contactId = UUID.randomUUID();
		customerContact = new Contact("Acme Client", organization);
		ReflectionTestUtils.setField(customerContact, "id", contactId);
		customerContact.setIsCustomer(true);
	}

	@Test
	void createNewInvoiceObject_storesCatalogItemAsJsonbSnapshotWithOverriddenPrice() {
		UUID catalogItemId = UUID.randomUUID();
		LineItem catalogItem = new LineItem(
				organization,
				"WEB-01",
				"Web Development",
				"Standard web development package",
				new BigDecimal("1.00"),
				new BigDecimal("120.00"),
				"400");
		catalogItem.setId(catalogItemId);

		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(invoiceTypeRepository.findById(invoiceTypeId))
				.thenReturn(Optional.of(customerInvoiceType));
		when(contactRepository.findById(contactId))
				.thenReturn(Optional.of(customerContact));
		when(lineItemRepository.findByIdAndOrganizationId(catalogItemId, orgId))
				.thenReturn(Optional.of(catalogItem));
		when(accountRepository.findAccountByCodeAndOrganization("400", orgId))
				.thenReturn(Optional.empty());
		when(invoiceRepository.getNextInvoiceSequence()).thenReturn(1L);
		when(invoiceRepository.existsByInvoiceNumberAndOrganizationId(any(), any())).thenReturn(false);
		when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

		// User selects catalogItemId and overrides unitAmount from 120.00 to 135.00 and quantity to 3.0
		CreateInvoiceRequest request = new CreateInvoiceRequest(
				invoiceTypeId,
				contactId,
				"EXCLUSIVE",
				List.of(new CreateInvoiceRequest.LineItems(
						catalogItemId,
						null, // falls back to catalog description
						3.0,
						135.00,
						null, // falls back to catalog accountCode "400"
						null,
						0)),
				LocalDate.now(),
				LocalDate.now().plusDays(15),
				"DRAFT",
				true,
				"PO-100",
				null,
				"Thank you for your business! Please remit within 15 days.");

		invoiceService.createNewInvoiceObject(request);

		verify(invoiceRepository).save(invoiceCaptor.capture());
		Invoice saved = invoiceCaptor.getValue();

		assertThat(saved.getNote()).isEqualTo("Thank you for your business! Please remit within 15 days.");
		assertThat(saved.getLineItems()).hasSize(1);
		InvoiceLineItemEmb snapshot = saved.getLineItems().get(0);
		assertThat(snapshot.getLineItemId()).isEqualTo(catalogItemId);
		assertThat(snapshot.getItemCode()).isEqualTo("WEB-01");
		assertThat(snapshot.getItemName()).isEqualTo("Web Development");
		assertThat(snapshot.getDescription()).isEqualTo("Standard web development package");
		assertThat(snapshot.getQuantity()).isEqualTo(3.0);
		assertThat(snapshot.getUnitAmount()).isEqualTo(135.00);
		assertThat(snapshot.getAccountCode()).isEqualTo("400");
		assertThat(snapshot.getLineAmount()).isEqualTo(405.00);
		assertThat(saved.getSubTotal()).isEqualTo(405.00);
		assertThat(saved.getGrandTotal()).isEqualByComparingTo("405.00");
	}

	@Test
	void createNewInvoiceObject_rejectsLineItemWithoutPredefinedCatalogId() {
		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(invoiceTypeRepository.findById(invoiceTypeId))
				.thenReturn(Optional.of(customerInvoiceType));
		when(contactRepository.findById(contactId))
				.thenReturn(Optional.of(customerContact));

		CreateInvoiceRequest request = new CreateInvoiceRequest(
				invoiceTypeId,
				contactId,
				"EXCLUSIVE",
				List.of(new CreateInvoiceRequest.LineItems(
						null,
						"Ad-hoc manual item",
						1.0,
						100.00,
						"400",
						null,
						0)),
				LocalDate.now(),
				LocalDate.now().plusDays(15),
				"DRAFT",
				true,
				null,
				null);

		assertThatThrownBy(() -> invoiceService.createNewInvoiceObject(request))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("predefined line item");
		verify(invoiceRepository, never()).save(any());
	}

	@Test
	void createNewInvoiceObject_rejectsUnknownOrForeignLineItemId() {
		UUID unknownId = UUID.randomUUID();
		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(invoiceTypeRepository.findById(invoiceTypeId))
				.thenReturn(Optional.of(customerInvoiceType));
		when(contactRepository.findById(contactId))
				.thenReturn(Optional.of(customerContact));
		when(lineItemRepository.findByIdAndOrganizationId(unknownId, orgId))
				.thenReturn(Optional.empty());

		CreateInvoiceRequest request = new CreateInvoiceRequest(
				invoiceTypeId,
				contactId,
				"EXCLUSIVE",
				List.of(new CreateInvoiceRequest.LineItems(
						unknownId,
						"Foreign item",
						1.0,
						100.00,
						"400",
						null,
						0)),
				LocalDate.now(),
				LocalDate.now().plusDays(15),
				"DRAFT",
				true,
				null,
				null);

		assertThatThrownBy(() -> invoiceService.createNewInvoiceObject(request))
				.isInstanceOf(EntityNotFoundException.class);
		verify(invoiceRepository, never()).save(any());
	}

	@Test
	void getInvoiceDetail_mapsJsonbLineItemsIncludingCatalogMetadata() {
		UUID invoiceId = UUID.randomUUID();
		UUID catalogItemId = UUID.randomUUID();

		Invoice invoice = new Invoice();
		invoice.setOrganization(organization);
		invoice.setInvoiceNumber("INV-2026-0042");
		invoice.setType(customerInvoiceType);
		invoice.setContact(customerContact);
		invoice.setDate(LocalDate.now());
		invoice.setDueDate(LocalDate.now().plusDays(30));
		invoice.setStatus("DRAFT");
		invoice.setNote("Custom customer message");
		invoice.setLineAmountTypes("EXCLUSIVE");
		invoice.setSubTotal(270.00);
		invoice.setTotalTax(BigDecimal.ZERO);
		invoice.setGrandTotal(new BigDecimal("270.00"));
		invoice.setLineItems(List.of(new InvoiceLineItemEmb(
				catalogItemId,
				"WEB-01",
				"Web Development",
				"Custom web work",
				2.0,
				135.00,
				"400",
				270.00,
				"NONE",
				BigDecimal.ZERO,
				0,
				new BigDecimal("270.00"))));

		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, orgId))
				.thenReturn(Optional.of(invoice));

		InvoiceDetailResponse detail = invoiceService.getInvoiceDetail(invoiceId);

		assertThat(detail.note()).isEqualTo("Custom customer message");
		assertThat(detail.lineItems()).hasSize(1);
		InvoiceDetailResponse.LineItemDetail row = detail.lineItems().get(0);
		assertThat(row.lineItemId()).isEqualTo(catalogItemId);
		assertThat(row.itemCode()).isEqualTo("WEB-01");
		assertThat(row.itemName()).isEqualTo("Web Development");
		assertThat(row.unitAmount()).isEqualTo(135.00);
		assertThat(row.total()).isEqualByComparingTo("270.00");
	}
}
