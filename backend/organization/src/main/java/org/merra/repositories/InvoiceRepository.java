package org.merra.repositories;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.merra.entities.Invoice;
import org.merra.entities.Organization;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.transaction.Transactional;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

	/**
	 * Updates the status of a specific invoice identified by its ID.
	 * Returns the number of rows affected (1 if successful, 0 if invoice not
	 * found).
	 *
	 * @param invoiceId The UUID of the invoice to update
	 * @param status    The new status to set (e.g., "DRAFT", "SUBMITTED",
	 *                  "AUTHORISED")
	 * @return The number of rows updated
	 */
	@Modifying
	@Transactional
	@Query("UPDATE Invoice i SET i.status = :status WHERE i.invoiceId = :invoiceId")
	int updateInvoiceStatus(
			@Param("invoiceId") UUID invoiceId,
			@Param("status") String status);

	/**
	 * Counts the number of invoices with a given status for a specific
	 * organization.
	 * Used to populate the organization dashboard with invoice status breakdowns.
	 *
	 * @param status       The invoice status to filter by (e.g., "DRAFT",
	 *                     "SUBMITTED", "AUTHORISED")
	 * @param organization The organization entity to scope the count to
	 * @return The total number of invoices matching the status and organization
	 */
	@Query("SELECT COUNT(i) FROM Invoice i WHERE i.status = :status AND i.organization = :organization")
	Integer countInvoiceStatusByOrganization(String status, Organization organization);

	/**
	 * Retrieves the next value from the invoice_number_seq database sequence.
	 * Used to generate unique, sequential invoice numbers.
	 *
	 * @return The next available invoice sequence number
	 */
	@Query(value = "SELECT nextval('invoice_number_seq')", nativeQuery = true)
	Long getNextInvoiceSequence();

	/**
	 * Checks if an invoice with the specified invoice number exists within an organization.
	 *
	 * @param invoiceNumber  The invoice number to check
	 * @param organizationId The organization UUID
	 * @return true if an invoice with the number exists in the organization, false otherwise
	 */
	@Query("SELECT COUNT(i) > 0 FROM Invoice i WHERE i.invoiceNumber = :invoiceNumber AND i.organization.id = :organizationId")
	boolean existsByInvoiceNumberAndOrganizationId(
			@Param("invoiceNumber") String invoiceNumber,
			@Param("organizationId") UUID organizationId);

	@Query("SELECT i FROM Invoice i WHERE i.organization.id = :organizationId ORDER BY i.createdAt DESC")
	List<Invoice> findAllByOrganizationId(@Param("organizationId") UUID organizationId);

	@Query("SELECT i FROM Invoice i WHERE i.invoiceId = :invoiceId AND i.organization.id = :organizationId")
	Optional<Invoice> findByInvoiceIdAndOrganizationId(
			@Param("invoiceId") UUID invoiceId,
			@Param("organizationId") UUID organizationId);

	@Query("""
			SELECT i FROM Invoice i
			JOIN FETCH i.contact c
			LEFT JOIN FETCH c.counterParty cp
			JOIN FETCH i.type t
			WHERE i.organization.id = :organizationId
			  AND UPPER(i.status) IN ('AUTHORISED', 'SUBMITTED')
			  AND (UPPER(t.type) = 'CUSTOMER_INVOICE' OR UPPER(t.type) LIKE '%RECEIVABLE%')
			  AND c.isCustomer = true
			  AND UPPER(c.contactStatus) = 'ACTIVE'
			  AND c.excludeFromInvoiceReminders = false
			  AND i.dueDate BETWEEN :minDueDate AND :maxDueDate
			""")
	List<Invoice> findEligibleCustomerInvoicesForReminder(
			@Param("organizationId") UUID organizationId,
			@Param("minDueDate") LocalDate minDueDate,
			@Param("maxDueDate") LocalDate maxDueDate);

	@Query("""
			SELECT COUNT(i)
			FROM Invoice i
			WHERE i.contact.id = :contactId
			  AND i.organization.id = :organizationId
			  AND UPPER(i.type.type) = UPPER(:invoiceType)
			""")
	long countByContactIdAndOrganizationIdAndType(
			@Param("contactId") UUID contactId,
			@Param("organizationId") UUID organizationId,
			@Param("invoiceType") String invoiceType);
}
