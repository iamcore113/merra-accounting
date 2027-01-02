package org.merra.dto;

public record ContactDeleteCheckResponse(
        boolean canDelete,
        long customerInvoiceCount,
        long supplierInvoiceCount,
        long invoiceReminderLogCount,
        long totalLinkedRecords,
        String reason) {
}
