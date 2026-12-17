package org.merra.services;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled background worker that periodically evaluates and dispatches due customer invoice reminders.
 */
@Component
public class InvoiceReminderScheduler {

    private final InvoiceReminderService invoiceReminderService;

    public InvoiceReminderScheduler(InvoiceReminderService invoiceReminderService) {
        this.invoiceReminderService = invoiceReminderService;
    }

    /**
     * Runs hourly by default (configurable via {@code app.invoice-reminders.cron}) so each
     * organization's configured timezone is respected while {@code invoice_reminder_logs} ensures
     * at-most-once delivery per invoice and due date.
     */
    @Scheduled(cron = "${app.invoice-reminders.cron:0 0 * * * *}")
    public void runDueInvoiceReminders() {
        invoiceReminderService.processAllDueInvoiceReminders();
    }
}
