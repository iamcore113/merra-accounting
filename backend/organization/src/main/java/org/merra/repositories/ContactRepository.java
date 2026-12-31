package org.merra.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.merra.entities.Contact;
import org.merra.repositories.projections.ContactsByOrganizationSelection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContactRepository extends JpaRepository<Contact, UUID> {
	// Contact status
	static final String CONTACT_STATUS_ACTIVE = "ACTIVE"; // The Contact is active and can be used in transactions
	static final String CONTACT_STATUS_ARCHIVED = "ARCHIVED"; // The Contact is archived and can no longer be used in
																// transactions
	static final String CONTACT_STATUS_GDPRREQUEST = "GDPRREQUEST"; // The Contact is the subject of a GDPR erasure
																	// request and can no longer be used in transactions

	@Query("""
			SELECT
				o.displayName AS organizationName,
				c.id AS id,
				c.name AS name,
				c.accountNumber AS accountNumber,
				c.emailAddress AS emailAddress,
				c.ccEmail AS ccEmail,
				c.isSupplier AS isSupplier,
				c.isCustomer AS isCustomer,
				c.contactStatus AS contactStatus,
				c.isTenant AS isTenant,
				cp.id AS counterPartyId,
				cp.displayName AS counterPartyName,
				c.counterpartyKey AS counterpartyKey,
				c.excludeFromInvoiceReminders AS excludeFromInvoiceReminders,
				c.paymentTerms AS paymentTerms
			FROM
				Contact c
			JOIN
				c.organization o
			LEFT JOIN
				c.counterParty cp
			WHERE
				o.id = :organizationId
			""")
	List<ContactsByOrganizationSelection> findContactsByOrganizationId(UUID organizationId);

	@Query(
			value = """
					SELECT
						o.displayName AS organizationName,
						c.id AS id,
						c.name AS name,
						c.accountNumber AS accountNumber,
						c.emailAddress AS emailAddress,
						c.ccEmail AS ccEmail,
						c.isSupplier AS isSupplier,
						c.isCustomer AS isCustomer,
						c.contactStatus AS contactStatus,
						c.isTenant AS isTenant,
						cp.id AS counterPartyId,
						cp.displayName AS counterPartyName,
						c.counterpartyKey AS counterpartyKey,
						c.excludeFromInvoiceReminders AS excludeFromInvoiceReminders,
						c.paymentTerms AS paymentTerms
					FROM Contact c
					JOIN c.organization o
					LEFT JOIN c.counterParty cp
					WHERE o.id = :organizationId
					  AND (
						:searchPattern = ''
						OR LOWER(c.name) LIKE :searchPattern
						OR LOWER(COALESCE(c.accountNumber, '')) LIKE :searchPattern
						OR LOWER(COALESCE(c.emailAddress, '')) LIKE :searchPattern
						OR LOWER(COALESCE(c.ccEmail, '')) LIKE :searchPattern
					  )
					ORDER BY LOWER(c.name) ASC
					""",
			countQuery = """
					SELECT COUNT(c)
					FROM Contact c
					JOIN c.organization o
					WHERE o.id = :organizationId
					  AND (
						:searchPattern = ''
						OR LOWER(c.name) LIKE :searchPattern
						OR LOWER(COALESCE(c.accountNumber, '')) LIKE :searchPattern
						OR LOWER(COALESCE(c.emailAddress, '')) LIKE :searchPattern
						OR LOWER(COALESCE(c.ccEmail, '')) LIKE :searchPattern
					  )
					""")
	Page<ContactsByOrganizationSelection> findContactsByOrganizationIdPaged(
			@Param("organizationId") UUID organizationId,
			@Param("searchPattern") String searchPattern,
			Pageable pageable);

	@Query("""
			SELECT COUNT(c) > 0
			FROM Contact c
			JOIN c.organization o
			WHERE o.id = :organizationId
			  AND LOWER(c.accountNumber) = LOWER(:accountNumber)
			""")
	boolean existsByAccountNumberAndOrganizationId(String accountNumber, UUID organizationId);

	@Query("""
			SELECT c
			FROM Contact c
			JOIN c.organization o
			WHERE c.id = :contactId
			  AND o.id = :organizationId
			""")
	Optional<Contact> findByIdAndOrganizationId(UUID contactId, UUID organizationId);

	@Query("""
			SELECT c
			FROM Contact c
			LEFT JOIN FETCH c.counterParty cp
			WHERE c.organization.id = :organizationId
			  AND c.isCustomer = true
			ORDER BY LOWER(c.name) ASC
			""")
	List<Contact> findCustomerContactsByOrganizationId(@org.springframework.data.repository.query.Param("organizationId") UUID organizationId);

	@Query("""
			SELECT COUNT(c)
			FROM Contact c
			WHERE c.organization.id = :organizationId
			  AND c.isCustomer = true
			""")
	long countCustomerContactsByOrganizationId(@org.springframework.data.repository.query.Param("organizationId") UUID organizationId);

	@Query("""
			SELECT COUNT(c)
			FROM Contact c
			WHERE c.organization.id = :organizationId
			  AND c.isCustomer = true
			  AND c.excludeFromInvoiceReminders = true
			""")
	long countExcludedCustomerContactsByOrganizationId(@org.springframework.data.repository.query.Param("organizationId") UUID organizationId);

	@Query("""
			SELECT LOWER(c.accountNumber)
			FROM Contact c
			WHERE c.organization.id = :organizationId
			  AND c.accountNumber IS NOT NULL
			  AND c.accountNumber <> ''
			""")
	List<String> findAccountNumbersLowerByOrganizationId(@org.springframework.data.repository.query.Param("organizationId") UUID organizationId);

	@Query("""
			SELECT LOWER(c.name)
			FROM Contact c
			WHERE c.organization.id = :organizationId
			  AND c.name IS NOT NULL
			  AND c.name <> ''
			""")
	List<String> findNamesLowerByOrganizationId(@org.springframework.data.repository.query.Param("organizationId") UUID organizationId);

	@Query("""
			SELECT LOWER(c.name)
			FROM Contact c
			WHERE c.name IS NOT NULL
			  AND c.name <> ''
			""")
	List<String> findAllNamesLower();
}
