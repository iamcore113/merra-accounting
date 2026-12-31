package org.merra.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.merra.dto.CreateInvoiceRequest;
import org.merra.entities.Contact;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceType;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.entities.embedded.InvoiceLineItemEmb;
import org.merra.entities.embedded.PaymentTermsEmb;
import org.merra.enums.PaymentTermTypes;
import org.merra.repositories.AccountRepository;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.InvoiceStatusCodeRepository;
import org.merra.repositories.InvoiceTypeRepository;
import org.merra.repositories.LineAmountTypeRepository;
import org.merra.repositories.LineItemRepository;
import org.merra.repositories.TaxRateRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.OrganizationAccessGuard;
import org.merra.utilities.InvoiceConstants;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class InvoicePaymentTermsTest {

    @Mock private InvoiceRepository invoiceRepository;
    @Mock private ContactRepository contactRepository;
    @Mock private UserWorkspaceStateRepository userWorkspaceStateRepository;
    @Mock private JournalService journalService;
    @Mock private AccountRepository accountRepository;
    @Mock private TaxRateRepository taxRateRepository;
    @Mock private InvoiceTypeRepository invoiceTypeRepository;
    @Mock private InvoiceStatusCodeRepository invoiceStatusCodeRepository;
    @Mock private LineAmountTypeRepository lineAmountTypeRepository;
    @Mock private RedisTemplate<String, Object> redisTemplate;
    @Mock private NetworkKeyService networkKeyService;
    @Mock private OrganizationAccessGuard organizationAccessGuard;
    @Mock private LineItemRepository lineItemRepository;

    @Captor
    private ArgumentCaptor<Invoice> invoiceCaptor;

    private InvoiceService invoiceService;
    private Organization organization;
    private UUID orgId;
    private UUID customerTypeId;
    private UUID supplierTypeId;
    private UUID contactId;
    private UUID catalogItemId;
    private InvoiceType customerInvoiceType;
    private InvoiceType supplierInvoiceType;
    private Contact contact;
    private LineItem catalogItem;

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
        organization.setPaymentTerms(new PaymentTermsEmb(
                new PaymentTermsEmb.Term(10, PaymentTermTypes.DAYSAFTERBILLDATE),
                new PaymentTermsEmb.Term(30, PaymentTermTypes.DAYSAFTERBILLDATE)
        ));

        customerTypeId = UUID.randomUUID();
        customerInvoiceType = new InvoiceType(InvoiceConstants.INVOICE_TYPE_CUSTOMER_INVOICE);
        supplierTypeId = UUID.randomUUID();
        supplierInvoiceType = new InvoiceType(InvoiceConstants.INVOICE_TYPE_SUPPLIER_INVOICE);

        contactId = UUID.randomUUID();
        contact = new Contact("Partner Co", organization);
        ReflectionTestUtils.setField(contact, "id", contactId);
        contact.setIsCustomer(true);
        contact.setIsSupplier(true);

        catalogItemId = UUID.randomUUID();
        catalogItem = new LineItem(
                organization,
                "SVC-01",
                "Consulting",
                "Consulting services",
                new BigDecimal("1.00"),
                new BigDecimal("100.00"),
                "400");
        catalogItem.setId(catalogItemId);
    }

    private void stubCommonCreateMocks(UUID typeId, InvoiceType type) {
        when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(organization));
        when(invoiceTypeRepository.findById(typeId)).thenReturn(Optional.of(type));
        when(contactRepository.findById(contactId)).thenReturn(Optional.of(contact));
        when(lineItemRepository.findByIdAndOrganizationId(catalogItemId, orgId)).thenReturn(Optional.of(catalogItem));
        when(accountRepository.findAccountByCodeAndOrganization("400", orgId)).thenReturn(Optional.empty());
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Creates sales invoice using organization default sales payment terms when dueDate is omitted")
    void createInvoice_usesOrganizationDefaultSalesTerms() {
        stubCommonCreateMocks(customerTypeId, customerInvoiceType);
        when(invoiceRepository.getNextInvoiceSequence()).thenReturn(1L);
        when(invoiceRepository.existsByInvoiceNumberAndOrganizationId(any(), any())).thenReturn(false);

        LocalDate today = LocalDate.now();
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                customerTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, null, "DRAFT", true, null, null);

        invoiceService.createNewInvoiceObject(request);

        verify(invoiceRepository).save(invoiceCaptor.capture());
        assertThat(invoiceCaptor.getValue().getDueDate()).isEqualTo(today.plusDays(30));
    }

    @Test
    @DisplayName("Creates sales invoice using contact-level sales override over organization default")
    void createInvoice_prefersContactPaymentTermsOverOrganizationDefault() {
        contact.setPaymentTerms(new PaymentTermsEmb(
                null,
                new PaymentTermsEmb.Term(14, PaymentTermTypes.DAYSAFTERBILLDATE)
        ));
        stubCommonCreateMocks(customerTypeId, customerInvoiceType);
        when(invoiceRepository.getNextInvoiceSequence()).thenReturn(2L);
        when(invoiceRepository.existsByInvoiceNumberAndOrganizationId(any(), any())).thenReturn(false);

        LocalDate today = LocalDate.now();
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                customerTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, null, "DRAFT", true, null, null);

        invoiceService.createNewInvoiceObject(request);

        verify(invoiceRepository).save(invoiceCaptor.capture());
        assertThat(invoiceCaptor.getValue().getDueDate()).isEqualTo(today.plusDays(14));
    }

    @Test
    @DisplayName("Creates supplier bill using bills payment terms and allows manual dueDate override")
    void createSupplierBill_usesBillsTermsAndAllowsManualOverride() {
        stubCommonCreateMocks(supplierTypeId, supplierInvoiceType);

        LocalDate today = LocalDate.now();
        CreateInvoiceRequest autoRequest = new CreateInvoiceRequest(
                supplierTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, null, "DRAFT", true, null, "BILL-001");

        invoiceService.createNewInvoiceObject(autoRequest);
        verify(invoiceRepository).save(invoiceCaptor.capture());
        assertThat(invoiceCaptor.getValue().getDueDate()).isEqualTo(today.plusDays(10));

        // Explicit manual due date overrides default payment terms
        LocalDate customDue = today.plusDays(45);
        CreateInvoiceRequest manualRequest = new CreateInvoiceRequest(
                supplierTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, customDue, "DRAFT", true, null, "BILL-002");

        invoiceService.createNewInvoiceObject(manualRequest);
        verify(invoiceRepository, org.mockito.Mockito.times(2)).save(invoiceCaptor.capture());
        assertThat(invoiceCaptor.getValue().getDueDate()).isEqualTo(customDue);
    }

    @Test
    @DisplayName("Allows updating due date when invoice status is DRAFT or SUBMITTED")
    void updateInvoice_allowsDueDateChangeWhenDraftOrSubmitted() {
        UUID invoiceId = UUID.randomUUID();
        LocalDate today = LocalDate.now();
        Invoice existing = buildExistingInvoice(invoiceId, "SUBMITTED", today, today.plusDays(15));

        when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(organization));
        when(invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, orgId)).thenReturn(Optional.of(existing));
        when(invoiceTypeRepository.findById(customerTypeId)).thenReturn(Optional.of(customerInvoiceType));
        when(contactRepository.findById(contactId)).thenReturn(Optional.of(contact));
        when(lineItemRepository.findByIdAndOrganizationId(catalogItemId, orgId)).thenReturn(Optional.of(catalogItem));
        when(accountRepository.findAccountByCodeAndOrganization("400", orgId)).thenReturn(Optional.empty());
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        LocalDate updatedDue = today.plusDays(60);
        CreateInvoiceRequest updateReq = new CreateInvoiceRequest(
                customerTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, updatedDue, "SUBMITTED", true, "REF-1", "INV-2026-0001");

        invoiceService.updateInvoice(invoiceId, updateReq);

        assertThat(existing.getDueDate()).isEqualTo(updatedDue);
    }

    @Test
    @DisplayName("Rejects changing due date when invoice status is AUTHORISED")
    void updateInvoice_rejectsDueDateChangeWhenAuthorised() {
        UUID invoiceId = UUID.randomUUID();
        LocalDate today = LocalDate.now();
        Invoice existing = buildExistingInvoice(invoiceId, "AUTHORISED", today, today.plusDays(15));

        when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(organization));
        when(invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, orgId)).thenReturn(Optional.of(existing));
        when(invoiceTypeRepository.findById(customerTypeId)).thenReturn(Optional.of(customerInvoiceType));
        when(contactRepository.findById(contactId)).thenReturn(Optional.of(contact));
        when(lineItemRepository.findByIdAndOrganizationId(catalogItemId, orgId)).thenReturn(Optional.of(catalogItem));
        when(accountRepository.findAccountByCodeAndOrganization("400", orgId)).thenReturn(Optional.empty());

        CreateInvoiceRequest updateReq = new CreateInvoiceRequest(
                customerTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, today.plusDays(45), "AUTHORISED", true, "REF-1", "INV-2026-0001");

        assertThatThrownBy(() -> invoiceService.updateInvoice(invoiceId, updateReq))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DRAFT or SUBMITTED");
    }

    @Test
    @DisplayName("Allows editing non-dueDate fields on AUTHORISED invoice when dueDate is unchanged")
    void updateInvoice_allowsUnchangedDueDateWhenAuthorised() {
        UUID invoiceId = UUID.randomUUID();
        LocalDate today = LocalDate.now();
        LocalDate originalDue = today.plusDays(15);
        Invoice existing = buildExistingInvoice(invoiceId, "AUTHORISED", today, originalDue);

        when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(organization));
        when(invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, orgId)).thenReturn(Optional.of(existing));
        when(invoiceTypeRepository.findById(customerTypeId)).thenReturn(Optional.of(customerInvoiceType));
        when(contactRepository.findById(contactId)).thenReturn(Optional.of(contact));
        when(lineItemRepository.findByIdAndOrganizationId(catalogItemId, orgId)).thenReturn(Optional.of(catalogItem));
        when(accountRepository.findAccountByCodeAndOrganization("400", orgId)).thenReturn(Optional.empty());
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateInvoiceRequest updateReq = new CreateInvoiceRequest(
                customerTypeId, contactId, "EXCLUSIVE",
                List.of(new CreateInvoiceRequest.LineItems(catalogItemId, null, 1.0, 100.0, null, null, 0)),
                today, originalDue, "AUTHORISED", true, "UPDATED-REF", "INV-2026-0001");

        invoiceService.updateInvoice(invoiceId, updateReq);

        assertThat(existing.getDueDate()).isEqualTo(originalDue);
        assertThat(existing.getReference()).isEqualTo("UPDATED-REF");
    }

    private Invoice buildExistingInvoice(UUID invoiceId, String status, LocalDate date, LocalDate dueDate) {
        Invoice invoice = new Invoice();
        ReflectionTestUtils.setField(invoice, "invoiceId", invoiceId);
        invoice.setOrganization(organization);
        invoice.setInvoiceNumber("INV-2026-0001");
        invoice.setType(customerInvoiceType);
        invoice.setContact(contact);
        invoice.setDate(date);
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setLineAmountTypes("EXCLUSIVE");
        invoice.setSubTotal(100.0);
        invoice.setTotalTax(BigDecimal.ZERO);
        invoice.setGrandTotal(new BigDecimal("100.00"));
        invoice.setLineItems(List.of(new InvoiceLineItemEmb(
                catalogItemId, "SVC-01", "Consulting", "Consulting services",
                1.0, 100.0, "400", 100.0, "NONE", BigDecimal.ZERO, 0, new BigDecimal("100.00"))));
        return invoice;
    }
}
