package org.merra.entities;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Audit log and idempotency record for dispatched invoice reminders.
 */
@Entity
@Table(name = "invoice_reminder_logs", uniqueConstraints = {
        @UniqueConstraint(
                name = "uq_invoice_reminder_logs_invoice_due_date",
                columnNames = { "invoice_id", "due_date_snapshot" })
})
public class InvoiceReminderLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, unique = true)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false, referencedColumnName = "id")
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false, referencedColumnName = "invoice_id")
    private Invoice invoice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contact_id", nullable = false, referencedColumnName = "contact_id")
    private Contact contact;

    @Column(name = "due_date_snapshot", nullable = false)
    private LocalDate dueDateSnapshot;

    @Column(name = "recipient_email", length = 255)
    private String recipientEmail;

    @Column(name = "email_sent", nullable = false)
    private boolean emailSent = false;

    @Column(name = "in_app_user_notified", nullable = false)
    private boolean inAppUserNotified = false;

    @Column(name = "in_app_org_notified", nullable = false)
    private boolean inAppOrgNotified = false;

    @Column(name = "sent_at", nullable = false)
    private OffsetDateTime sentAt;

    public InvoiceReminderLog() {
    }

    @PrePersist
    protected void onCreate() {
        if (this.sentAt == null) {
            this.sentAt = OffsetDateTime.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public Organization getOrganization() {
        return organization;
    }

    public void setOrganization(Organization organization) {
        this.organization = organization;
    }

    public Invoice getInvoice() {
        return invoice;
    }

    public void setInvoice(Invoice invoice) {
        this.invoice = invoice;
    }

    public Contact getContact() {
        return contact;
    }

    public void setContact(Contact contact) {
        this.contact = contact;
    }

    public LocalDate getDueDateSnapshot() {
        return dueDateSnapshot;
    }

    public void setDueDateSnapshot(LocalDate dueDateSnapshot) {
        this.dueDateSnapshot = dueDateSnapshot;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public void setRecipientEmail(String recipientEmail) {
        this.recipientEmail = recipientEmail;
    }

    public boolean isEmailSent() {
        return emailSent;
    }

    public void setEmailSent(boolean emailSent) {
        this.emailSent = emailSent;
    }

    public boolean isInAppUserNotified() {
        return inAppUserNotified;
    }

    public void setInAppUserNotified(boolean inAppUserNotified) {
        this.inAppUserNotified = inAppUserNotified;
    }

    public boolean isInAppOrgNotified() {
        return inAppOrgNotified;
    }

    public void setInAppOrgNotified(boolean inAppOrgNotified) {
        this.inAppOrgNotified = inAppOrgNotified;
    }

    public OffsetDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(OffsetDateTime sentAt) {
        this.sentAt = sentAt;
    }
}
