package org.merra.repositories;

import java.time.LocalDate;
import java.util.UUID;

import org.merra.entities.InvoiceReminderLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceReminderLogRepository extends JpaRepository<InvoiceReminderLog, UUID> {

    @Query("""
            SELECT COUNT(l) > 0
            FROM InvoiceReminderLog l
            WHERE l.invoice.invoiceId = :invoiceId
              AND l.dueDateSnapshot = :dueDateSnapshot
            """)
    boolean existsByInvoiceIdAndDueDateSnapshot(
            @Param("invoiceId") UUID invoiceId,
            @Param("dueDateSnapshot") LocalDate dueDateSnapshot);

    @Query("""
            SELECT COUNT(l)
            FROM InvoiceReminderLog l
            WHERE l.contact.id = :contactId
              AND l.organization.id = :organizationId
            """)
    long countByContactIdAndOrganizationId(
            @Param("contactId") UUID contactId,
            @Param("organizationId") UUID organizationId);
}
