package org.merra.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.merra.dto.InvoiceReminderContactResponse;
import org.merra.dto.InvoiceReminderSettingsResponse;
import org.merra.dto.UpdateInvoiceReminderSettingsRequest;
import org.merra.entities.Contact;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceReminderLog;
import org.merra.entities.InvoiceType;
import org.merra.entities.Organization;
import org.merra.entities.UserAccount;
import org.merra.enums.NotificationScope;
import org.merra.enums.NotificationType;
import org.merra.enums.StatusEn;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.InvoiceReminderLogRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.OrganizationRepository;
import org.merra.repositories.UserAccountRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.utilities.InvoiceConstants;
import org.springframework.test.util.ReflectionTestUtils;

class InvoiceReminderServiceTest {

    private OrganizationRepository organizationRepository;
    private ContactRepository contactRepository;
    private InvoiceRepository invoiceRepository;
    private InvoiceReminderLogRepository logRepository;
    private UserWorkspaceStateRepository workspaceStateRepository;
    private UserAccountRepository userAccountRepository;
    private NotificationService notificationService;
    private NotificationEmailService notificationEmailService;
    private InvoiceReminderService service;

    private Organization billingOrg;
    private Organization counterPartyOrg;
    private Contact customerContact;
    private UserAccount customerUser;
    private Invoice invoice;

    @BeforeEach
    void setUp() {
        organizationRepository = mock(OrganizationRepository.class);
        contactRepository = mock(ContactRepository.class);
        invoiceRepository = mock(InvoiceRepository.class);
        logRepository = mock(InvoiceReminderLogRepository.class);
        workspaceStateRepository = mock(UserWorkspaceStateRepository.class);
        userAccountRepository = mock(UserAccountRepository.class);
        notificationService = mock(NotificationService.class);
        notificationEmailService = mock(NotificationEmailService.class);

        service = new InvoiceReminderService(
                organizationRepository,
                contactRepository,
                invoiceRepository,
                logRepository,
                workspaceStateRepository,
                userAccountRepository,
                notificationService,
                notificationEmailService);

        billingOrg = new Organization();
        billingOrg.setId(UUID.randomUUID());
        billingOrg.setDisplayName("Billing Org");
        billingOrg.setDefaultCurrency("USD");
        billingOrg.setTimeZone("UTC");
        billingOrg.setStatus(StatusEn.ACTIVE_ACCOUNT);
        billingOrg.setEmail("billing@merra.example");

        counterPartyOrg = new Organization();
        counterPartyOrg.setId(UUID.randomUUID());
        counterPartyOrg.setDisplayName("Customer Tenant Org");

        customerContact = new Contact("Acme Customer", billingOrg);
        ReflectionTestUtils.setField(customerContact, "id", UUID.randomUUID());
        customerContact.setIsCustomer(true);
        customerContact.setEmailAddress("customer@merra.example");
        customerContact.setIsTenant(true);
        customerContact.setCounterParty(counterPartyOrg);
        customerContact.setExcludeFromInvoiceReminders(false);

        customerUser = new UserAccount("customer@merra.example", "secret");
        ReflectionTestUtils.setField(customerUser, "userId", UUID.randomUUID());
        customerUser.setIsEnabled(true);

        invoice = new Invoice();
        ReflectionTestUtils.setField(invoice, "invoiceId", UUID.randomUUID());
        invoice.setInvoiceNumber("INV-0001");
        invoice.setOrganization(billingOrg);
        invoice.setContact(customerContact);
        invoice.setType(new InvoiceType(InvoiceConstants.INVOICE_TYPE_CUSTOMER_INVOICE));
        invoice.setStatus(InvoiceConstants.INVOICE_STATUS_AUTHORISED);
        invoice.setDueDate(LocalDate.now().plusDays(2));
        invoice.setGrandTotal(new BigDecimal("150.00"));
    }

    @Test
    void defaultsToEnabledAndThreeDaysAndAllowsUpdating() {
        when(workspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(billingOrg));
        when(contactRepository.countCustomerContactsByOrganizationId(billingOrg.getId())).thenReturn(4L);
        when(contactRepository.countExcludedCustomerContactsByOrganizationId(billingOrg.getId())).thenReturn(1L);
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceReminderSettingsResponse defaults = service.getSettings();
        assertTrue(defaults.enabled());
        assertEquals(3, defaults.daysBeforeDue());
        assertEquals(4L, defaults.totalCustomerCount());
        assertEquals(1L, defaults.excludedCustomerCount());

        InvoiceReminderSettingsResponse updated = service.updateSettings(
                new UpdateInvoiceReminderSettingsRequest(false, 7));
        assertFalse(updated.enabled());
        assertEquals(7, updated.daysBeforeDue());
    }

    @Test
    void setContactExclusionRejectsSupplierOnlyContacts() {
        Contact supplierOnly = new Contact("Supplier Only", billingOrg);
        UUID supplierId = UUID.randomUUID();
        ReflectionTestUtils.setField(supplierOnly, "id", supplierId);
        supplierOnly.setIsCustomer(false);
        supplierOnly.setIsSupplier(true);

        when(workspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(billingOrg));
        when(contactRepository.findByIdAndOrganizationId(supplierId, billingOrg.getId()))
                .thenReturn(Optional.of(supplierOnly));

        assertThrows(IllegalArgumentException.class, () -> service.setContactExclusion(supplierId, true));
    }

    @Test
    void setContactExclusionUpdatesCustomerContact() {
        when(workspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(billingOrg));
        when(contactRepository.findByIdAndOrganizationId(customerContact.getId(), billingOrg.getId()))
                .thenReturn(Optional.of(customerContact));
        when(contactRepository.save(any(Contact.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceReminderContactResponse res = service.setContactExclusion(customerContact.getId(), true);
        assertTrue(res.excludeFromInvoiceReminders());
    }

    @Test
    void schedulerSendsEmailAndBothUserAndCounterpartyOrgNotificationsOnce() {
        when(organizationRepository.findActiveOrganizationsWithInvoiceRemindersEnabled(StatusEn.ACTIVE_ACCOUNT))
                .thenReturn(List.of(billingOrg));
        when(invoiceRepository.findEligibleCustomerInvoicesForReminder(
                eq(billingOrg.getId()), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(invoice));
        when(logRepository.existsByInvoiceIdAndDueDateSnapshot(invoice.getInvoiceId(), invoice.getDueDate()))
                .thenReturn(false)
                .thenReturn(true);
        when(notificationEmailService.sendInvoiceReminderEmail(
                eq("customer@merra.example"), anyString(), eq(billingOrg), eq(invoice), anyLong()))
                .thenReturn(true);
        when(userAccountRepository.findUserByEmailIgnoreCase("customer@merra.example"))
                .thenReturn(Optional.of(customerUser));
        when(notificationService.createNotification(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(new org.merra.dto.NotificationResponse(
                        UUID.randomUUID(),
                        NotificationScope.USER,
                        NotificationType.INVOICE_REMINDER,
                        "Invoice Payment Reminder",
                        "Outstanding invoice",
                        billingOrg.getId(),
                        java.util.Map.of(),
                        false,
                        null,
                        java.time.OffsetDateTime.now())));
        when(logRepository.save(any(InvoiceReminderLog.class))).thenAnswer(inv -> inv.getArgument(0));

        int firstRun = service.processAllDueInvoiceReminders();
        int secondRun = service.processAllDueInvoiceReminders();

        assertEquals(1, firstRun);
        assertEquals(0, secondRun);

        verify(notificationEmailService, times(1))
                .sendInvoiceReminderEmail(eq("customer@merra.example"), anyString(), eq(billingOrg), eq(invoice), anyLong());
        verify(notificationService, times(1)).createNotification(
                eq(NotificationScope.USER),
                eq(customerUser),
                eq(billingOrg.getId()),
                eq(NotificationType.INVOICE_REMINDER),
                anyString(),
                anyString(),
                contains(":USER:" + customerUser.getUserId()),
                anyMap());
        verify(notificationService, times(1)).createNotification(
                eq(NotificationScope.ORGANIZATION),
                isNull(),
                eq(counterPartyOrg.getId()),
                eq(NotificationType.INVOICE_REMINDER),
                anyString(),
                anyString(),
                contains(":ORG:" + counterPartyOrg.getId()),
                anyMap());
        verify(logRepository, times(1)).save(any(InvoiceReminderLog.class));
    }

    @Test
    void schedulerSkipsExcludedCustomerContacts() {
        customerContact.setExcludeFromInvoiceReminders(true);
        when(organizationRepository.findActiveOrganizationsWithInvoiceRemindersEnabled(StatusEn.ACTIVE_ACCOUNT))
                .thenReturn(List.of(billingOrg));
        when(invoiceRepository.findEligibleCustomerInvoicesForReminder(
                eq(billingOrg.getId()), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(invoice));
        when(logRepository.existsByInvoiceIdAndDueDateSnapshot(invoice.getInvoiceId(), invoice.getDueDate()))
                .thenReturn(false);

        int count = service.processAllDueInvoiceReminders();

        assertEquals(0, count);
        verifyNoInteractions(notificationEmailService);
        verifyNoInteractions(notificationService);
        verify(logRepository, never()).save(any());
    }
}
