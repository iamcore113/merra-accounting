package org.merra.services;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.merra.dto.InvoiceReminderContactResponse;
import org.merra.dto.InvoiceReminderSettingsResponse;
import org.merra.dto.UpdateInvoiceReminderSettingsRequest;
import org.merra.entities.Contact;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceReminderLog;
import org.merra.entities.Organization;
import org.merra.entities.UserAccount;
import org.merra.enums.NotificationScope;
import org.merra.enums.NotificationType;
import org.merra.enums.StatusEn;
import org.merra.exceptions.OrganizationExceptions;
import org.merra.repositories.ContactRepository;
import org.merra.repositories.InvoiceReminderLogRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.OrganizationRepository;
import org.merra.repositories.UserAccountRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.OrganizationAccessGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityNotFoundException;

/**
 * Manages organization-level invoice reminder settings, per-customer contact exclusions,
 * and scheduled dispatch of customer invoice payment reminders.
 */
@Service
public class InvoiceReminderService {

    private static final Logger logger = LoggerFactory.getLogger(InvoiceReminderService.class);
    private static final int DEFAULT_DAYS_BEFORE_DUE = 3;

    private final OrganizationRepository organizationRepository;
    private final ContactRepository contactRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceReminderLogRepository invoiceReminderLogRepository;
    private final UserWorkspaceStateRepository userWorkspaceStateRepository;
    private final UserAccountRepository userAccountRepository;
    private final NotificationService notificationService;
    private final NotificationEmailService notificationEmailService;
    private final OrganizationAccessGuard organizationAccessGuard;

    public InvoiceReminderService(
            OrganizationRepository organizationRepository,
            ContactRepository contactRepository,
            InvoiceRepository invoiceRepository,
            InvoiceReminderLogRepository invoiceReminderLogRepository,
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            UserAccountRepository userAccountRepository,
            NotificationService notificationService,
            NotificationEmailService notificationEmailService) {
        this(organizationRepository, contactRepository, invoiceRepository, invoiceReminderLogRepository,
                userWorkspaceStateRepository, userAccountRepository, notificationService, notificationEmailService, null);
    }

    @Autowired
    public InvoiceReminderService(
            OrganizationRepository organizationRepository,
            ContactRepository contactRepository,
            InvoiceRepository invoiceRepository,
            InvoiceReminderLogRepository invoiceReminderLogRepository,
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            UserAccountRepository userAccountRepository,
            NotificationService notificationService,
            NotificationEmailService notificationEmailService,
            @Autowired(required = false) OrganizationAccessGuard organizationAccessGuard) {
        this.organizationRepository = organizationRepository;
        this.contactRepository = contactRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceReminderLogRepository = invoiceReminderLogRepository;
        this.userWorkspaceStateRepository = userWorkspaceStateRepository;
        this.userAccountRepository = userAccountRepository;
        this.notificationService = notificationService;
        this.notificationEmailService = notificationEmailService;
        this.organizationAccessGuard = organizationAccessGuard;
    }

    @Transactional(readOnly = true)
    public InvoiceReminderSettingsResponse getSettings() {
        if (organizationAccessGuard != null) {
            organizationAccessGuard.checkInvoiceRemindersRead();
        }
        Organization currentOrg = getCurrentOrganization();
        return toSettingsResponse(currentOrg);
    }

    @Transactional
    public InvoiceReminderSettingsResponse updateSettings(UpdateInvoiceReminderSettingsRequest request) {
        if (organizationAccessGuard != null) {
            organizationAccessGuard.checkInvoiceRemindersManage();
        }
        if (request == null) {
            throw new IllegalArgumentException("Invoice reminder settings request cannot be null.");
        }
        Organization currentOrg = getCurrentOrganization();
        currentOrg.setInvoiceRemindersEnabled(Boolean.TRUE.equals(request.enabled()));
        currentOrg.setInvoiceReminderDaysBefore(request.daysBeforeDue());
        Organization saved = organizationRepository.save(currentOrg);
        return toSettingsResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<InvoiceReminderContactResponse> getCustomerContacts() {
        if (organizationAccessGuard != null) {
            organizationAccessGuard.checkInvoiceRemindersRead();
        }
        Organization currentOrg = getCurrentOrganization();
        return contactRepository.findCustomerContactsByOrganizationId(currentOrg.getId())
                .stream()
                .map(this::toContactResponse)
                .toList();
    }

    @Transactional
    public InvoiceReminderContactResponse setContactExclusion(UUID contactId, boolean excluded) {
        if (organizationAccessGuard != null) {
            organizationAccessGuard.checkInvoiceRemindersManage();
        }
        if (contactId == null) {
            throw new IllegalArgumentException("Contact ID cannot be null.");
        }
        Organization currentOrg = getCurrentOrganization();
        Contact contact = contactRepository.findByIdAndOrganizationId(contactId, currentOrg.getId())
                .orElseThrow(() -> new EntityNotFoundException("Contact not found with ID: " + contactId));

        if (!Boolean.TRUE.equals(contact.getIsCustomer())) {
            throw new IllegalArgumentException("Only customer contacts can be configured for invoice reminders.");
        }

        contact.setExcludeFromInvoiceReminders(excluded);
        Contact saved = contactRepository.save(contact);
        return toContactResponse(saved);
    }

    @Transactional
    public List<InvoiceReminderContactResponse> bulkSetContactExclusions(List<UUID> excludedContactIds) {
        if (organizationAccessGuard != null) {
            organizationAccessGuard.checkInvoiceRemindersManage();
        }
        Organization currentOrg = getCurrentOrganization();
        Set<UUID> excludedSet = excludedContactIds != null ? new HashSet<>(excludedContactIds) : Set.of();

        List<Contact> customers = contactRepository.findCustomerContactsByOrganizationId(currentOrg.getId());
        for (Contact customer : customers) {
            boolean shouldExclude = excludedSet.contains(customer.getId());
            if (!Boolean.valueOf(shouldExclude).equals(customer.getExcludeFromInvoiceReminders())) {
                customer.setExcludeFromInvoiceReminders(shouldExclude);
                contactRepository.save(customer);
            }
        }
        return customers.stream().map(this::toContactResponse).toList();
    }

    /**
     * Scans all active organizations with invoice reminders enabled and sends reminders
     * for eligible customer invoices entering the configured due-date window.
     *
     * @return total number of invoice reminders dispatched in this run
     */
    @Transactional
    public int processAllDueInvoiceReminders() {
        List<Organization> enabledOrgs = organizationRepository
                .findActiveOrganizationsWithInvoiceRemindersEnabled(StatusEn.ACTIVE_ACCOUNT);

        int totalSent = 0;
        for (Organization org : enabledOrgs) {
            try {
                totalSent += processRemindersForOrganization(org);
            } catch (Exception e) {
                logger.error("Failed processing invoice reminders for organization {}: {}",
                        org.getId(), e.getMessage(), e);
            }
        }
        if (totalSent > 0) {
            logger.info("Dispatched {} invoice reminder(s) across {} organization(s)", totalSent, enabledOrgs.size());
        }
        return totalSent;
    }

    @Transactional
    public int processRemindersForOrganization(Organization org) {
        if (org == null || !Boolean.TRUE.equals(org.getInvoiceRemindersEnabled())) {
            return 0;
        }
        int daysBefore = org.getInvoiceReminderDaysBefore() != null
                ? Math.max(0, org.getInvoiceReminderDaysBefore())
                : DEFAULT_DAYS_BEFORE_DUE;
        ZoneId zoneId = resolveZoneId(org.getTimeZone());
        LocalDate orgToday = LocalDate.now(zoneId);
        LocalDate maxDueDate = orgToday.plusDays(daysBefore);

        List<Invoice> candidates = invoiceRepository.findEligibleCustomerInvoicesForReminder(
                org.getId(), orgToday, maxDueDate);

        int dispatched = 0;
        for (Invoice invoice : candidates) {
            if (invoice.getDueDate() == null) {
                continue;
            }
            if (invoiceReminderLogRepository.existsByInvoiceIdAndDueDateSnapshot(
                    invoice.getInvoiceId(), invoice.getDueDate())) {
                continue;
            }
            if (dispatchReminderForInvoice(org, invoice, orgToday)) {
                dispatched++;
            }
        }
        return dispatched;
    }

    private boolean dispatchReminderForInvoice(Organization org, Invoice invoice, LocalDate orgToday) {
        Contact contact = invoice.getContact();
        if (contact == null || Boolean.TRUE.equals(contact.getExcludeFromInvoiceReminders())) {
            return false;
        }

        long daysUntilDue = ChronoUnit.DAYS.between(orgToday, invoice.getDueDate());
        String contactEmail = contact.getEmailAddress() != null ? contact.getEmailAddress().trim() : null;

        boolean emailSent = false;
        if (contactEmail != null && !contactEmail.isBlank() && notificationEmailService != null) {
            emailSent = notificationEmailService.sendInvoiceReminderEmail(
                    contactEmail, contact.getName(), org, invoice, daysUntilDue);
        }

        boolean userNotified = false;
        if (contactEmail != null && !contactEmail.isBlank() && notificationService != null) {
            OptionalWrapper userResult = notifyMatchingMerraUser(org, invoice, contactEmail, daysUntilDue);
            userNotified = userResult.notified();
        }

        boolean orgNotified = false;
        if (Boolean.TRUE.equals(contact.getIsTenant())
                && contact.getCounterParty() != null
                && contact.getCounterParty().getId() != null
                && notificationService != null) {
            orgNotified = notifyCounterpartyOrganization(org, invoice, contact.getCounterParty(), daysUntilDue);
        }

        InvoiceReminderLog log = new InvoiceReminderLog();
        log.setOrganization(org);
        log.setInvoice(invoice);
        log.setContact(contact);
        log.setDueDateSnapshot(invoice.getDueDate());
        log.setRecipientEmail(contactEmail);
        log.setEmailSent(emailSent);
        log.setInAppUserNotified(userNotified);
        log.setInAppOrgNotified(orgNotified);

        try {
            invoiceReminderLogRepository.save(log);
            return true;
        } catch (DataIntegrityViolationException ex) {
            logger.debug("Reminder log already exists for invoice {} and due date {}",
                    invoice.getInvoiceId(), invoice.getDueDate());
            return false;
        }
    }

    private OptionalWrapper notifyMatchingMerraUser(
            Organization billingOrg,
            Invoice invoice,
            String contactEmail,
            long daysUntilDue) {
        return userAccountRepository.findUserByEmailIgnoreCase(contactEmail)
                .filter(UserAccount::isEnabled)
                .map(matchedUser -> {
                    String dedupKey = "INVOICE_REMINDER:" + invoice.getInvoiceId()
                            + ":" + invoice.getDueDate()
                            + ":USER:" + matchedUser.getUserId();
                    String dueText = daysUntilDue == 0
                            ? "today"
                            : "in " + daysUntilDue + (daysUntilDue == 1 ? " day" : " days");
                    Map<String, Object> metadata = buildInvoiceReminderMetadata(billingOrg, invoice, daysUntilDue);
                    boolean created = notificationService.createNotification(
                            NotificationScope.USER,
                            matchedUser,
                            billingOrg.getId(),
                            NotificationType.INVOICE_REMINDER,
                            "Invoice Payment Reminder",
                            "Outstanding invoice " + invoice.getInvoiceNumber()
                                    + " from \"" + billingOrg.getDisplayName() + "\" is due " + dueText + ".",
                            dedupKey,
                            metadata).isPresent();
                    return new OptionalWrapper(created);
                })
                .orElse(new OptionalWrapper(false));
    }

    private boolean notifyCounterpartyOrganization(
            Organization billingOrg,
            Invoice invoice,
            Organization counterPartyOrg,
            long daysUntilDue) {
        String dedupKey = "INVOICE_REMINDER:" + invoice.getInvoiceId()
                + ":" + invoice.getDueDate()
                + ":ORG:" + counterPartyOrg.getId();
        String dueText = daysUntilDue == 0
                ? "today"
                : "in " + daysUntilDue + (daysUntilDue == 1 ? " day" : " days");
        Map<String, Object> metadata = buildInvoiceReminderMetadata(billingOrg, invoice, daysUntilDue);
        metadata.put("counterPartyOrganizationId", counterPartyOrg.getId().toString());
        return notificationService.createNotification(
                NotificationScope.ORGANIZATION,
                null,
                counterPartyOrg.getId(),
                NotificationType.INVOICE_REMINDER,
                "Invoice Payment Reminder",
                "Outstanding invoice " + invoice.getInvoiceNumber()
                        + " from \"" + billingOrg.getDisplayName() + "\" is due " + dueText + ".",
                dedupKey,
                metadata).isPresent();
    }

    private Map<String, Object> buildInvoiceReminderMetadata(
            Organization billingOrg,
            Invoice invoice,
            long daysUntilDue) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("billingOrganizationId", billingOrg.getId().toString());
        metadata.put("billingOrganizationName", billingOrg.getDisplayName());
        metadata.put("invoiceId", invoice.getInvoiceId().toString());
        metadata.put("invoiceNumber", invoice.getInvoiceNumber());
        metadata.put("dueDate", invoice.getDueDate().toString());
        metadata.put("daysUntilDue", daysUntilDue);
        if (invoice.getGrandTotal() != null) {
            metadata.put("amount", invoice.getGrandTotal().toPlainString());
        }
        if (billingOrg.getDefaultCurrency() != null) {
            metadata.put("currency", billingOrg.getDefaultCurrency());
        }
        return metadata;
    }

    private ZoneId resolveZoneId(String timeZone) {
        if (timeZone == null || timeZone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timeZone.trim());
        } catch (DateTimeException e) {
            logger.warn("Invalid organization timezone '{}'; falling back to UTC", timeZone);
            return ZoneOffset.UTC;
        }
    }

    private Organization getCurrentOrganization() {
        return userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
                .orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));
    }

    private InvoiceReminderSettingsResponse toSettingsResponse(Organization org) {
        long totalCustomers = contactRepository.countCustomerContactsByOrganizationId(org.getId());
        long excludedCustomers = contactRepository.countExcludedCustomerContactsByOrganizationId(org.getId());
        boolean enabled = org.getInvoiceRemindersEnabled() == null || Boolean.TRUE.equals(org.getInvoiceRemindersEnabled());
        int days = org.getInvoiceReminderDaysBefore() != null ? org.getInvoiceReminderDaysBefore() : DEFAULT_DAYS_BEFORE_DUE;
        return new InvoiceReminderSettingsResponse(
                org.getId(),
                enabled,
                days,
                excludedCustomers,
                totalCustomers
        );
    }

    private InvoiceReminderContactResponse toContactResponse(Contact c) {
        return new InvoiceReminderContactResponse(
                c.getId(),
                c.getName(),
                c.getEmailAddress(),
                c.getAccountNumber(),
                c.getContactStatus(),
                Boolean.TRUE.equals(c.getIsTenant()),
                c.getCounterParty() != null ? c.getCounterParty().getId() : null,
                c.getCounterParty() != null ? c.getCounterParty().getDisplayName() : null,
                Boolean.TRUE.equals(c.getExcludeFromInvoiceReminders())
        );
    }

    private record OptionalWrapper(boolean notified) {
    }
}
