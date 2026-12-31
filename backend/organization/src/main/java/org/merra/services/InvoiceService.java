package org.merra.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.merra.dto.CreateInvoiceRequest;
import org.merra.dto.InvoiceDetailResponse;
import org.merra.dto.InvoiceListResponse;
import org.merra.dto.InvoiceMetaDataResponse;
import org.merra.dto.UpdateInvoiceResponse;
import org.merra.embedded.PhoneDetailsEmb;
import org.merra.entities.Contact;
import org.merra.entities.Invoice;
import org.merra.entities.InvoiceType;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.entities.OrganizationAddresses;
import org.merra.entities.embedded.ContactAddressEmb;
import org.merra.entities.embedded.InvoiceActionsEmb;
import org.merra.entities.embedded.InvoiceLineItemEmb;
import org.merra.exception.ResourceAlreadyExistsException;
import org.merra.exceptions.OrganizationExceptions;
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
import org.merra.utilities.PaymentTermsCalculator;
import org.merra.utilities.RedisKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import jakarta.validation.constraints.NotNull;
import org.springframework.validation.annotation.Validated;

/**
 * When you select an AccountCode for a line item,
 * that account often has a default TaxType associated with it in Xero.
 * However, you can override this default by explicitly setting TaxType
 * in your API request.
 */
@Service
@Validated
public class InvoiceService {
	private final InvoiceRepository invoiceRepository;
	private final ContactRepository contactRepository;
	private final JournalService journalService;
	private final AccountRepository accountRepository;
	private final TaxRateRepository taxRateRepository;
	private final InvoiceTypeRepository invoiceTypeRepository;
	private final InvoiceStatusCodeRepository invoiceStatusCodeRepository;
	private final LineAmountTypeRepository lineAmountTypeRepository;
	private final UserWorkspaceStateRepository userWorkspaceStateRepository;
	private final RedisTemplate<String, Object> redisTemplate;
	private final NetworkKeyService networkKeyService;
	private final OrganizationAccessGuard organizationAccessGuard;
	private final LineItemRepository lineItemRepository;

	public InvoiceService(
			InvoiceRepository invoiceRepository,
			ContactRepository contactRepository,
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			JournalService journalService,
			AccountRepository accountRepository,
			TaxRateRepository taxRateRepository,
			InvoiceTypeRepository invoiceTypeRepository,
			InvoiceStatusCodeRepository invoiceStatusCodeRepository,
			LineAmountTypeRepository lineAmountTypeRepository,
			RedisTemplate<String, Object> redisTemplate,
			NetworkKeyService networkKeyService) {
		this(invoiceRepository, contactRepository, userWorkspaceStateRepository, journalService, accountRepository,
				taxRateRepository, invoiceTypeRepository, invoiceStatusCodeRepository, lineAmountTypeRepository,
				redisTemplate, networkKeyService, null, null);
	}

	public InvoiceService(
			InvoiceRepository invoiceRepository,
			ContactRepository contactRepository,
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			JournalService journalService,
			AccountRepository accountRepository,
			TaxRateRepository taxRateRepository,
			InvoiceTypeRepository invoiceTypeRepository,
			InvoiceStatusCodeRepository invoiceStatusCodeRepository,
			LineAmountTypeRepository lineAmountTypeRepository,
			RedisTemplate<String, Object> redisTemplate,
			NetworkKeyService networkKeyService,
			OrganizationAccessGuard organizationAccessGuard) {
		this(invoiceRepository, contactRepository, userWorkspaceStateRepository, journalService, accountRepository,
				taxRateRepository, invoiceTypeRepository, invoiceStatusCodeRepository, lineAmountTypeRepository,
				redisTemplate, networkKeyService, organizationAccessGuard, null);
	}

	@Autowired
	public InvoiceService(
			InvoiceRepository invoiceRepository,
			ContactRepository contactRepository,
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			JournalService journalService,
			AccountRepository accountRepository,
			TaxRateRepository taxRateRepository,
			InvoiceTypeRepository invoiceTypeRepository,
			InvoiceStatusCodeRepository invoiceStatusCodeRepository,
			LineAmountTypeRepository lineAmountTypeRepository,
			RedisTemplate<String, Object> redisTemplate,
			NetworkKeyService networkKeyService,
			@Autowired(required = false) OrganizationAccessGuard organizationAccessGuard,
			@Autowired(required = false) LineItemRepository lineItemRepository) {
		this.redisTemplate = redisTemplate;
		this.userWorkspaceStateRepository = userWorkspaceStateRepository;
		this.invoiceRepository = invoiceRepository;
		this.contactRepository = contactRepository;
		this.journalService = journalService;
		this.accountRepository = accountRepository;
		this.taxRateRepository = taxRateRepository;
		this.invoiceTypeRepository = invoiceTypeRepository;
		this.invoiceStatusCodeRepository = invoiceStatusCodeRepository;
		this.lineAmountTypeRepository = lineAmountTypeRepository;
		this.networkKeyService = networkKeyService;
		this.organizationAccessGuard = organizationAccessGuard;
		this.lineItemRepository = lineItemRepository;
	}

	/**
	 * Creates a new invoice object from the provided request data.
	 * 
	 * This method performs the following operations:
	 * - Creates a new Invoice entity instance
	 * - Validates that the organization exists in the current tenant context
	 * - Sets the invoice type from the request
	 * - Retrieves and assigns the contact entity, applying default discount if
	 * available
	 * - Processes and sets line items with discount calculations
	 * - Calculates total invoice amounts including taxes and discounts
	 * - Sets invoice dates (issue date and due date)
	 * - Sets invoice status (defaults to "DRAFT" if not provided)
	 * - Configures invoice actions based on the status
	 * - Sets the invoice reference number
	 * - Persists the invoice to the database
	 * 
	 * @param request The CreateInvoiceRequest containing all invoice data including
	 *                type, contact, line items, dates, status, and reference
	 * @throws EntityNotFoundException if organization or contact is not found
	 */
	@Transactional
	public void createNewInvoiceObject(@NotNull CreateInvoiceRequest request) {
		// Initialize a new Invoice entity
		Invoice invoice = new Invoice();

		// Retrieve and associate the current organization from user context
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));
		invoice.setOrganization(currentOrganization);

		// Retrieve and set the invoice type
		final InvoiceType invoiceType = invoiceTypeRepository.findById(request.invoiceType())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_INVOICE_TYPE));
		invoice.setType(invoiceType);

		// Retrieve and associate the contact entity
		Contact getContact = contactRepository.findById(request.contact())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CONTACT_OBJ));
		invoice.setContact(getContact);

		// Validate Merra Network subscription key if contact is a network tenant
		networkKeyService.validateSubscription(getContact);

		// Validate contact type constraint with invoice type
		boolean isCustomerInvoice = invoiceType.getType().equalsIgnoreCase(InvoiceConstants.INVOICE_TYPE_CUSTOMER_INVOICE)
				|| invoiceType.getType().toUpperCase().contains("RECEIVABLE");
		boolean isSupplierInvoice = isSupplierInvoiceType(invoiceType);

		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkInvoiceWrite(isSupplierInvoice, request.status());
		}

		boolean contactIsCustomer = Boolean.TRUE.equals(getContact.getIsCustomer());
		boolean contactIsSupplier = Boolean.TRUE.equals(getContact.getIsSupplier());

		// Validate customer invoice constraints
		if (isCustomerInvoice && !contactIsCustomer) {
			// Disallow customer invoice for a contact that is not marked as a customer
			throw new IllegalArgumentException("Cannot create a customer invoice for a contact that is not a customer");
		}
		// Validate supplier invoice constraints
		if (isSupplierInvoice && !contactIsSupplier) {
			// Disallow supplier invoice for a contact that is not marked as a supplier
			throw new IllegalArgumentException("Cannot create a supplier invoice for a contact that is not a supplier");
		}

		final Integer contactDefaultDiscount = getContact.getDefaultDiscount();

		// Process and set line items with calculations and discounts
		setLineItems(invoice, request.lineItems(), request.lineAmountType(), contactDefaultDiscount,
				currentOrganization.getId(), false);
		// Calculate invoice totals, subtotals, and tax amounts
		calculateInvoice(invoice);

		// Set invoice issue and due dates (using effective payment terms when dueDate is not explicitly supplied)
		LocalDate effectiveIssueDate = request.date() != null ? request.date() : LocalDate.now();
		LocalDate effectiveDueDate = request.dueDate();
		if (effectiveDueDate == null) {
			effectiveDueDate = PaymentTermsCalculator.resolveDefaultDueDate(
					currentOrganization, getContact, isSupplierInvoice, effectiveIssueDate);
			if (effectiveDueDate == null) {
				throw new IllegalArgumentException(
						"Due date is required when no default payment terms are configured.");
			}
		}
		if (effectiveDueDate.isBefore(effectiveIssueDate)) {
			throw new IllegalArgumentException("Due date cannot be earlier than issue date.");
		}
		invoice.setDate(effectiveIssueDate);
		invoice.setDueDate(effectiveDueDate);

		// Set invoice status
		final String status = request.status();
		invoice.setStatus(status);

		// Configure allowed invoice actions based on status
		setInvoiceActions(invoice, status);

		// Resolve invoice number according to invoice type constraints
		String invoiceNumber = request.invoiceNumber();
		if (invoiceNumber != null) {
			// Trim leading and trailing whitespace from the provided invoice number
			invoiceNumber = invoiceNumber.trim();
		}

		// Handle customer invoice number generation and validation rules
		if (isCustomerInvoice) {
			// Generate auto-incremented invoice number if not explicitly provided
			if (invoiceNumber == null || invoiceNumber.isBlank()) {
				invoiceNumber = generateUniqueCustomerInvoiceNumber(currentOrganization.getId());
			} else {
				// Validate that customer invoice number starts with the required 'INV-' prefix
				if (!invoiceNumber.toUpperCase().startsWith("INV-")) {
					throw new IllegalArgumentException("Customer invoice number must be prefixed with 'INV-'");
				}
				// Ensure customer invoice number does not exceed character limit
				if (invoiceNumber.length() > 13) {
					throw new IllegalArgumentException("Customer invoice number cannot exceed 13 characters");
				}
				// Ensure customer invoice number is unique within the organization
				if (invoiceRepository.existsByInvoiceNumberAndOrganizationId(invoiceNumber, currentOrganization.getId())) {
					throw new ResourceAlreadyExistsException(
							"Customer invoice number '" + invoiceNumber + "' already exists for this organization");
				}
			}
		// Handle supplier invoice number validation rules
		} else if (isSupplierInvoice) {
			// Supplier invoices require an invoice number from the supplier
			if (invoiceNumber == null || invoiceNumber.isBlank()) {
				throw new IllegalArgumentException("Invoice number is required for supplier invoices");
			}
			// Ensure supplier invoice number does not exceed character limit
			if (invoiceNumber.length() > 13) {
				throw new IllegalArgumentException("Supplier invoice number cannot exceed 13 characters");
			}
			// Supplier invoice numbers are non-unique and not forced to be prefixed with "INV-"
		// Fallback handling for any other invoice types
		} else {
			// Auto-generate invoice number if missing for generic invoice types
			if (invoiceNumber == null || invoiceNumber.isBlank()) {
				invoiceNumber = generateUniqueCustomerInvoiceNumber(currentOrganization.getId());
			// Ensure generic invoice number does not exceed character limit
			} else if (invoiceNumber.length() > 13) {
				throw new IllegalArgumentException("Invoice number cannot exceed 13 characters");
			}
		}

		// Set resolved invoice number, optional reference, optional customer note, and logo customization
		invoice.setInvoiceNumber(invoiceNumber);
		invoice.setReference(request.reference());
		invoice.setNote(request.note() != null && !request.note().isBlank() ? request.note().trim() : null);
		applyInvoiceLogo(invoice, request.logoMode(), request.customLogo());

		// Persist the invoice entity to the database
		Invoice savedInvoice = invoiceRepository.save(invoice);

		// Automatically create double-entry journal records if the invoice is immediately authorised
		if (InvoiceConstants.INVOICE_STATUS_AUTHORISED.equalsIgnoreCase(status)) {
			// Post journal entries for the line items of the authorised invoice
			journalService.entry(
					savedInvoice.getLineItems(),
					currentOrganization,
					savedInvoice);
		}
	}

	/**
	 * Configures the available actions for an invoice based on its current status.
	 * 
	 * This method determines what operations can be performed on an invoice by
	 * setting
	 * action flags in the InvoiceActionsEmb embedded object. Currently, only
	 * invoices
	 * with "DRAFT" status can be edited or deleted.
	 * 
	 * Action rules:
	 * - DRAFT status: Edit and Delete actions are enabled
	 * - Other statuses: No actions enabled (default behavior)
	 * 
	 * @param invoice The Invoice entity to configure actions for
	 * @param status  The current status of the invoice (e.g., "DRAFT", "SENT",
	 *                "PAID")
	 */
	private void setInvoiceActions(Invoice invoice, @NotNull String status) {
		InvoiceActionsEmb invoiceActions = new InvoiceActionsEmb();
		String normalized = normalizeStatus(status);
		boolean isPreAuthorised = InvoiceConstants.INVOICE_STATUS_DRAFT.equals(normalized)
				|| InvoiceConstants.INVOICE_STATUS_SUBMITTED.equals(normalized);
		boolean isAuthorised = InvoiceConstants.INVOICE_STATUS_AUTHORISED.equals(normalized)
				|| "APPROVED".equals(normalized);

		invoiceActions.setDelete(isPreAuthorised);
		invoiceActions.setEdit(isPreAuthorised || isAuthorised);

		invoice.setActions(invoiceActions);
	}

	private static String normalizeStatus(String status) {
		return status == null ? InvoiceConstants.INVOICE_STATUS_DRAFT : status.trim().toUpperCase();
	}

	/**
	 * Enforces forward-only invoice status transitions so users cannot undo statuses
	 * or restore voided/paid invoices.
	 */
	private static void validateStatusTransition(String currentStatus, String targetStatus) {
		String from = normalizeStatus(currentStatus);
		String to = normalizeStatus(targetStatus);

		if (from.equals(to)) {
			return;
		}

		switch (from) {
			case InvoiceConstants.INVOICE_STATUS_DRAFT -> {
				if (InvoiceConstants.INVOICE_STATUS_SUBMITTED.equals(to)
						|| InvoiceConstants.INVOICE_STATUS_AUTHORISED.equals(to)) {
					return;
				}
				throw new IllegalStateException(
						"Draft invoices can only be moved forward to SUBMITTED or AUTHORISED.");
			}
			case InvoiceConstants.INVOICE_STATUS_SUBMITTED -> {
				if (InvoiceConstants.INVOICE_STATUS_AUTHORISED.equals(to)) {
					return;
				}
				throw new IllegalStateException(
						"Submitted invoices cannot be reverted to Draft and can only move forward to AUTHORISED.");
			}
			case InvoiceConstants.INVOICE_STATUS_AUTHORISED, "APPROVED" -> {
				if (InvoiceConstants.INVOICE_STATUS_PAID.equals(to)
						|| InvoiceConstants.INVOICE_STATUS_VOIDED.equals(to)) {
					return;
				}
				throw new IllegalStateException(
						"Authorised invoices cannot be reverted to an earlier status. They can only be marked as PAID or VOIDED.");
			}
			case InvoiceConstants.INVOICE_STATUS_PAID -> throw new IllegalStateException(
					"Paid invoices are finalized and cannot be changed to another status.");
			case InvoiceConstants.INVOICE_STATUS_VOIDED -> throw new IllegalStateException(
					"Voided invoices are permanently cancelled and cannot be restored to another status.");
			case InvoiceConstants.INVOICE_STATUS_DELETED -> throw new IllegalStateException(
					"Deleted invoices cannot be restored.");
			default -> throw new IllegalStateException(
					"Invalid status transition from " + from + " to " + to + ".");
		}
	}

	private static void assertInvoiceEditable(String currentStatus) {
		String normalized = normalizeStatus(currentStatus);
		if (InvoiceConstants.INVOICE_STATUS_PAID.equals(normalized)) {
			throw new IllegalStateException("Paid invoices cannot be edited.");
		}
		if (InvoiceConstants.INVOICE_STATUS_VOIDED.equals(normalized)) {
			throw new IllegalStateException("Voided invoices are cancelled and cannot be edited.");
		}
		if (InvoiceConstants.INVOICE_STATUS_DELETED.equals(normalized)) {
			throw new IllegalStateException("Deleted invoices cannot be edited.");
		}
	}

	/**
	 * This method is used to set the lineAmount type and LineItems of an invoice.
	 * 
	 * @param invoice               - accepts {@linkplain Invoice} object type.
	 * @param lineItemsSet          - {@linkplain java.util.Set} object that holds
	 *                              {@linkplain CreateInvoiceRequest.LineItems}
	 *                              objects.
	 * @param lineAmountTypeRequest - {@linkplain java.util.String} object type.
	 * @return - modified {@linkplain Invoice} object
	 */
	private Invoice setLineItems(
			@NotNull Invoice invoice,
			@NotNull List<CreateInvoiceRequest.LineItems> lineItemsList,
			String lineAmountTypeRequest, // could be null or blank if not provided in the request
			Integer customerDefaultDiscount,
			@NotNull UUID organizationId,
			boolean isUpdate) {
		final String getLineAmountType = (lineAmountTypeRequest != null && !lineAmountTypeRequest.isBlank())
				? lineAmountTypeRequest
				: InvoiceConstants.INVOICE_LINE_AMOUNT_TYPE_EXCLUSIVE;

		invoice.setLineAmountTypes(getLineAmountType);

		Map<UUID, InvoiceLineItemEmb> existingSnapshotsById = new HashMap<>();
		boolean hasLegacySnapshotsWithoutId = false;
		if (isUpdate && invoice.getLineItems() != null) {
			for (InvoiceLineItemEmb prev : invoice.getLineItems()) {
				if (prev != null && prev.getLineItemId() != null) {
					existingSnapshotsById.putIfAbsent(prev.getLineItemId(), prev);
				} else if (prev != null) {
					hasLegacySnapshotsWithoutId = true;
				}
			}
		}
		final boolean allowLegacyNullLineItemId = isUpdate && hasLegacySnapshotsWithoutId;

		List<InvoiceLineItemEmb> lineItems = lineItemsList
				.stream()
				.map(lineItem -> {
					UUID selectedLineItemId = lineItem.lineItemId();
					LineItem catalogItem = null;
					InvoiceLineItemEmb fallbackSnapshot = null;

					if (selectedLineItemId == null) {
						if (!allowLegacyNullLineItemId) {
							throw new IllegalArgumentException(
									"A predefined line item must be selected for every invoice row.");
						}
					} else {
						if (lineItemRepository != null) {
							catalogItem = lineItemRepository
									.findByIdAndOrganizationId(selectedLineItemId, organizationId)
									.orElse(null);
						}
						if (catalogItem == null) {
							if (isUpdate && existingSnapshotsById.containsKey(selectedLineItemId)) {
								fallbackSnapshot = existingSnapshotsById.get(selectedLineItemId);
							} else {
								throw new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_LINE_ITEM);
							}
						}
					}

					String itemCode = catalogItem != null
							? catalogItem.getItemCode()
							: (fallbackSnapshot != null ? fallbackSnapshot.getItemCode() : null);
					String itemName = catalogItem != null
							? catalogItem.getName()
							: (fallbackSnapshot != null ? fallbackSnapshot.getItemName() : null);

					String effectiveDescription = (lineItem.description() != null && !lineItem.description().isBlank())
							? lineItem.description().trim()
							: (catalogItem != null
									? catalogItem.getDescription()
									: (fallbackSnapshot != null ? fallbackSnapshot.getDescription() : null));
					if (effectiveDescription == null || effectiveDescription.isBlank()) {
						throw new IllegalArgumentException("description component cannot be null or blank.");
					}

					Double effectiveQuantity = lineItem.quantity() != null
							? lineItem.quantity()
							: (catalogItem != null && catalogItem.getQuantity() != null
									? catalogItem.getQuantity().doubleValue()
									: (fallbackSnapshot != null ? fallbackSnapshot.getQuantity() : null));
					if (effectiveQuantity == null || effectiveQuantity < 1.0) {
						throw new IllegalArgumentException("quantity component must be at least 1.0.");
					}

					Double effectiveUnitAmount = lineItem.unitAmount() != null
							? lineItem.unitAmount()
							: (catalogItem != null && catalogItem.getUnitAmount() != null
									? catalogItem.getUnitAmount().doubleValue()
									: (fallbackSnapshot != null ? fallbackSnapshot.getUnitAmount() : null));
					if (effectiveUnitAmount == null || effectiveUnitAmount < 0.0) {
						throw new IllegalArgumentException("unitAmount component cannot be null or negative.");
					}

					String effectiveAccountCode = (lineItem.accountCode() != null && !lineItem.accountCode().isBlank())
							? lineItem.accountCode().trim()
							: (catalogItem != null
									? catalogItem.getAccountCode()
									: (fallbackSnapshot != null ? fallbackSnapshot.getAccountCode() : null));
					if (effectiveAccountCode == null || effectiveAccountCode.isBlank()) {
						throw new IllegalArgumentException("accountCode component cannot be null or blank.");
					}

					InvoiceLineItemEmb createLineItem = new InvoiceLineItemEmb();
					createLineItem.setLineItemId(selectedLineItemId);
					createLineItem.setItemCode(itemCode);
					createLineItem.setItemName(itemName != null ? itemName : effectiveDescription);

					String taxType = null;
					if (lineItem.overrideTaxType() == null || lineItem.overrideTaxType().isBlank()) {
						Optional<AccountLookup> accountLookupOpt = accountRepository
								.findAccountByCodeAndOrganization(effectiveAccountCode, organizationId);
						if (accountLookupOpt.isPresent() && accountLookupOpt.get().getTaxType() != null
								&& !accountLookupOpt.get().getTaxType().isBlank()) {
							taxType = accountLookupOpt.get().getTaxType();
						} else {
							taxType = "NONE";
						}
					} else {
						taxType = lineItem.overrideTaxType();
					}

					Integer discountRate = lineItem.discountRate() != null && lineItem.discountRate() > 0
							? lineItem.discountRate()
							: (customerDefaultDiscount != null && customerDefaultDiscount > 0 ? customerDefaultDiscount : null);

					Double calculateLineAmount = discountRate != null
							? effectiveQuantity * effectiveUnitAmount * ((100.0 - discountRate) / 100.0)
							: effectiveQuantity * effectiveUnitAmount;

					if (discountRate != null) {
						createLineItem.setDiscountRate(discountRate);
					}

					BigDecimal netLineAmount = BigDecimal.valueOf(
							calculateLineAmount != null ? calculateLineAmount : (effectiveQuantity * effectiveUnitAmount));

					BigDecimal effectiveRate = BigDecimal.ZERO;
					if (taxType != null && !taxType.isBlank() && !taxType.equalsIgnoreCase("NONE")) {
						effectiveRate = taxRateRepository.findEffectiveRateByOrganziationId(
								organizationId, taxType).orElse(BigDecimal.ZERO);
					}

					BigDecimal taxRate = effectiveRate.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
					BigDecimal calculateTaxAmount = BigDecimal.ZERO;
					BigDecimal lineItemTotal = BigDecimal.ZERO;

					if (getLineAmountType
							.compareToIgnoreCase(InvoiceConstants.INVOICE_LINE_AMOUNT_TYPE_EXCLUSIVE) == 0) {
						calculateTaxAmount = netLineAmount.multiply(taxRate).setScale(2, RoundingMode.HALF_UP);
						lineItemTotal = netLineAmount.add(calculateTaxAmount).setScale(2, RoundingMode.HALF_UP);

					} else if (getLineAmountType
							.compareToIgnoreCase(InvoiceConstants.INVOICE_LINE_AMOUNT_TYPE_INCLUSIVE) == 0) {
						BigDecimal onePlusTaxRate = BigDecimal.ONE.add(taxRate);
						BigDecimal netPrice = netLineAmount.divide(onePlusTaxRate, 4, RoundingMode.HALF_UP);
						calculateTaxAmount = netLineAmount.subtract(netPrice).setScale(2, RoundingMode.HALF_UP);
						lineItemTotal = netLineAmount.setScale(2, RoundingMode.HALF_UP);
						calculateLineAmount = lineItemTotal.subtract(calculateTaxAmount).doubleValue();

					} else {
						calculateTaxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
						lineItemTotal = netLineAmount.setScale(2, RoundingMode.HALF_UP);
					}

					createLineItem.setDescription(effectiveDescription);
					createLineItem.setQuantity(effectiveQuantity);
					createLineItem.setUnitAmount(effectiveUnitAmount);
					createLineItem.setLineAmount(calculateLineAmount != null ? calculateLineAmount : netLineAmount.doubleValue());
					createLineItem.setAccountCode(effectiveAccountCode);
					createLineItem.setTaxAmount(calculateTaxAmount);
					createLineItem.setTaxType(taxType != null && !taxType.isBlank() ? taxType : "NONE");
					createLineItem.setTotal(lineItemTotal);

					return createLineItem;
				})
				.collect(Collectors.toList());

		invoice.setLineItems(lineItems);

		return invoice;
	}

	/**
	 * This method will calculate the invoice's subTotal,
	 * totalTax, and grandTotal
	 * 
	 * @param invoice - accepts {@linkplain Invoice} object type
	 * @return - returns modified {@linkplain Invoice} object
	 */
	private Invoice calculateInvoice(Invoice invoice) {
		/**
		 * This is the sum of all LineAmount values across all LineItems on the invoice,
		 * before any taxes are applied.
		 */
		Double subTotal = invoice.getLineItems().stream()
				.mapToDouble(lineAmount -> lineAmount.getLineAmount())
				.sum();

		invoice.setSubTotal(subTotal);

		// Calculate and set total tax
		BigDecimal totalTax = invoice.getLineItems().stream()
				.map(InvoiceLineItemEmb::getTaxAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		invoice.setTotalTax(totalTax);

		// Calculate and set grand total
		BigDecimal grandTotal = BigDecimal.valueOf(subTotal).add(totalTax);
		invoice.setGrandTotal(grandTotal);

		return invoice;
	}

	/**
	 * This method will update the invoice's status.
	 * 
	 * @param invoiceId - accepts {@linkplain java.util.UUID} object type.
	 * @param status    - accepts {@linkplain java.util.String} object type.
	 * @return - {@linkplain UpdateInvoiceResponse} object type.
	 */
	@Transactional
	public UpdateInvoiceResponse updateInvoiceStatus(
			@NotNull UUID invoiceId,
			@NotNull String status) {
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

		Invoice findInvoiceById = invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, currentOrganization.getId())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_INVOICE));
		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkInvoiceWrite(isSupplierInvoiceType(findInvoiceById.getType()), status);
		}
		final String formerStatus = findInvoiceById.getStatus();
		final String targetStatus = normalizeStatus(status);

		validateStatusTransition(formerStatus, targetStatus);

		findInvoiceById.setStatus(targetStatus);
		setInvoiceActions(findInvoiceById, targetStatus);
		invoiceRepository.save(findInvoiceById);

		/**
		 * If the status is updated to AUTHORISED, post the double-entry journal.
		 * If the status is updated to VOIDED, post a reversing journal to cancel financial impact
		 * while preserving audit history.
		 */
		if (InvoiceConstants.INVOICE_STATUS_AUTHORISED.equals(targetStatus)
				&& !InvoiceConstants.INVOICE_STATUS_AUTHORISED.equalsIgnoreCase(formerStatus)) {
			journalService.entry(
					findInvoiceById.getLineItems(),
					findInvoiceById.getOrganization(),
					findInvoiceById);
		} else if (InvoiceConstants.INVOICE_STATUS_VOIDED.equals(targetStatus)
				&& !InvoiceConstants.INVOICE_STATUS_VOIDED.equalsIgnoreCase(formerStatus)) {
			journalService.reverseForVoid(findInvoiceById);
		}

		String currentStatus = findInvoiceById.getStatus();

		return new UpdateInvoiceResponse(
				findInvoiceById.getInvoiceId(),
				formerStatus,
				currentStatus);
	}

	/**
	 * Updates an existing invoice with new header, contact, dates, status, and line items.
	 *
	 * @param invoiceId The invoice UUID
	 * @param request   The update data
	 * @return The updated InvoiceDetailResponse
	 */
	@Transactional
	public InvoiceDetailResponse updateInvoice(@NotNull UUID invoiceId, @NotNull CreateInvoiceRequest request) {
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

		Invoice invoice = invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, currentOrganization.getId())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_INVOICE));

		assertInvoiceEditable(invoice.getStatus());
		validateStatusTransition(invoice.getStatus(), request.status());

		// Set the invoice type
		final InvoiceType invoiceType = invoiceTypeRepository.findById(request.invoiceType())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_INVOICE_TYPE));
		final boolean formerIsSupplier = isSupplierInvoiceType(invoice.getType());
		final boolean targetIsSupplier = isSupplierInvoiceType(invoiceType);
		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkInvoiceWrite(formerIsSupplier, invoice.getStatus());
			organizationAccessGuard.checkInvoiceWrite(targetIsSupplier, request.status());
		}
		invoice.setType(invoiceType);

		// Set invoice contact
		Contact getContact = contactRepository.findById(request.contact())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CONTACT_OBJ));
		invoice.setContact(getContact);

		// Validate Merra Network subscription key if contact is a network tenant
		networkKeyService.validateSubscription(getContact);

		// Validate contact type constraint with invoice type
		boolean isCustomerInvoice = invoiceType.getType().equalsIgnoreCase(InvoiceConstants.INVOICE_TYPE_CUSTOMER_INVOICE)
				|| invoiceType.getType().toUpperCase().contains("RECEIVABLE");
		boolean isSupplierInvoice = isSupplierInvoiceType(invoiceType);

		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkInvoiceWrite(isSupplierInvoice, request.status());
		}

		boolean contactIsCustomer = Boolean.TRUE.equals(getContact.getIsCustomer());
		boolean contactIsSupplier = Boolean.TRUE.equals(getContact.getIsSupplier());

		if (isCustomerInvoice && !contactIsCustomer) {
			throw new IllegalArgumentException("Cannot create a customer invoice for a contact that is not a customer");
		}
		if (isSupplierInvoice && !contactIsSupplier) {
			throw new IllegalArgumentException("Cannot create a supplier invoice for a contact that is not a supplier");
		}

		final Integer contactDefaultDiscount = getContact.getDefaultDiscount();

		setLineItems(invoice, request.lineItems(), request.lineAmountType(), contactDefaultDiscount,
				currentOrganization.getId(), true);
		calculateInvoice(invoice);

		final String formerStatus = invoice.getStatus();
		final String normalizedFormerStatus = normalizeStatus(formerStatus);
		final boolean canChangeDueDate = InvoiceConstants.INVOICE_STATUS_DRAFT.equals(normalizedFormerStatus)
				|| InvoiceConstants.INVOICE_STATUS_SUBMITTED.equals(normalizedFormerStatus);

		LocalDate effectiveIssueDate = request.date() != null ? request.date() : invoice.getDate();
		invoice.setDate(effectiveIssueDate);

		if (request.dueDate() != null) {
			if (!canChangeDueDate && !Objects.equals(invoice.getDueDate(), request.dueDate())) {
				throw new IllegalStateException(
						"Invoice due date can only be changed when the invoice status is DRAFT or SUBMITTED.");
			}
			if (canChangeDueDate) {
				if (effectiveIssueDate != null && request.dueDate().isBefore(effectiveIssueDate)) {
					throw new IllegalArgumentException("Due date cannot be earlier than issue date.");
				}
				invoice.setDueDate(request.dueDate());
			}
		} else if (canChangeDueDate && effectiveIssueDate != null) {
			LocalDate calculatedDue = PaymentTermsCalculator.resolveDefaultDueDate(
					currentOrganization, getContact, isSupplierInvoice, effectiveIssueDate);
			if (calculatedDue != null) {
				invoice.setDueDate(calculatedDue);
			}
		}

		final String status = normalizeStatus(request.status());
		invoice.setStatus(status);
		setInvoiceActions(invoice, status);

		if (request.reference() != null) {
			invoice.setReference(request.reference());
		}
		invoice.setNote(request.note() != null && !request.note().isBlank() ? request.note().trim() : null);
		if (request.logoMode() != null || request.customLogo() != null) {
			applyInvoiceLogo(invoice, request.logoMode(), request.customLogo());
		}

		// If transitioning to AUTHORISED, create journal entry; if transitioning to VOIDED, reverse it
		if (!InvoiceConstants.INVOICE_STATUS_AUTHORISED.equalsIgnoreCase(formerStatus)
				&& InvoiceConstants.INVOICE_STATUS_AUTHORISED.equals(status)) {
			journalService.entry(
					invoice.getLineItems(),
					invoice.getOrganization(),
					invoice);
		} else if (!InvoiceConstants.INVOICE_STATUS_VOIDED.equalsIgnoreCase(formerStatus)
				&& InvoiceConstants.INVOICE_STATUS_VOIDED.equals(status)) {
			journalService.reverseForVoid(invoice);
		}

		invoiceRepository.save(invoice);
		return getInvoiceDetail(invoiceId);
	}

	/**
	 * Deletes an invoice from the current organization.
	 *
	 * @param invoiceId The invoice UUID
	 */
	@Transactional
	public void deleteInvoice(@NotNull UUID invoiceId) {
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

		Invoice invoice = invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, currentOrganization.getId())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_INVOICE));

		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkInvoiceDelete(isSupplierInvoiceType(invoice.getType()));
		}

		String currentStatus = normalizeStatus(invoice.getStatus());
		if (InvoiceConstants.INVOICE_STATUS_AUTHORISED.equals(currentStatus) || "APPROVED".equals(currentStatus)) {
			throw new IllegalStateException(
					"Authorised invoices cannot be deleted. Void the invoice instead to cancel it while preserving audit history.");
		}
		if (InvoiceConstants.INVOICE_STATUS_PAID.equals(currentStatus)) {
			throw new IllegalStateException("Paid invoices cannot be deleted.");
		}
		if (InvoiceConstants.INVOICE_STATUS_VOIDED.equals(currentStatus)) {
			throw new IllegalStateException(
					"Voided invoices cannot be deleted because they remain on record for audit history.");
		}

		invoiceRepository.delete(invoice);
	}

	private static boolean isSupplierInvoiceType(InvoiceType invoiceType) {
		if (invoiceType == null || invoiceType.getType() == null) {
			return false;
		}
		String upper = invoiceType.getType().toUpperCase();
		return invoiceType.getType().equalsIgnoreCase(InvoiceConstants.INVOICE_TYPE_SUPPLIER_INVOICE)
				|| upper.contains("PAYABLE")
				|| upper.contains("BILL");
	}

	/**
	 * Generates a unique customer invoice number using the invoice sequence and current year.
	 * Guarantees uniqueness within the organization.
	 *
	 * @param organizationId The organization UUID
	 * @return A unique, formatted invoice number in the pattern INV-YYYY-NNNN.
	 */
	private String generateUniqueCustomerInvoiceNumber(UUID organizationId) {
		int year = LocalDate.now().getYear();
		String invoiceNumber;
		do {
			Long nextVal = invoiceRepository.getNextInvoiceSequence();
			invoiceNumber = String.format("INV-%d-%04d", year, nextVal);
		} while (invoiceRepository.existsByInvoiceNumberAndOrganizationId(invoiceNumber, organizationId));

		return invoiceNumber;
	}

	public boolean checkInvoiceNumberExists(String invoiceNumber) {
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));
		return invoiceRepository.existsByInvoiceNumberAndOrganizationId(invoiceNumber, currentOrganization.getId());
	}

	/**
	 * Retrieves the invoice metadata, including status codes, types, and line
	 * amount types.
	 * The metadata is retrieved from Redis cache if present; otherwise, it is
	 * queried from the
	 * database, cached for a constant duration, and returned.
	 *
	 * @return The InvoiceMetaDataResponse containing the sets of status codes,
	 *         types, and line amount types.
	 */
	private String toTitleCase(String input) {
		if (input == null || input.isEmpty()) {
			return input;
		}
		StringBuilder titleCase = new StringBuilder();
		boolean nextTitleCase = true;

		for (char c : input.toCharArray()) {
			if (c == '_' || c == ' ' || c == '-') {
				titleCase.append(' ');
				nextTitleCase = true;
			} else if (nextTitleCase) {
				titleCase.append(Character.toTitleCase(c));
				nextTitleCase = false;
			} else {
				titleCase.append(Character.toLowerCase(c));
			}
		}

		return titleCase.toString().trim();
	}

	public InvoiceMetaDataResponse metadata() {
		InvoiceMetaDataResponse metaDataCache = (InvoiceMetaDataResponse) redisTemplate.opsForValue()
				.get(RedisKeys.INVOICE_METADATA);

		if (metaDataCache == null) {
			Set<InvoiceMetaDataResponse.InvoiceStatusCode> statusCodes = invoiceStatusCodeRepository.findAll().stream()
					.map(s -> new InvoiceMetaDataResponse.InvoiceStatusCode(s.getId(), s.getCode()))
					.collect(Collectors.toSet());

			Set<InvoiceMetaDataResponse.InvoiceType> invoiceTypes = invoiceTypeRepository.findAll().stream()
					.map(t -> new InvoiceMetaDataResponse.InvoiceType(t.getId(), toTitleCase(t.getType())))
					.collect(Collectors.toSet());

			Set<InvoiceMetaDataResponse.LineAmountType> lineAmountTypes = lineAmountTypeRepository.findAll().stream()
					.map(t -> new InvoiceMetaDataResponse.LineAmountType(t.getId(), toTitleCase(t.getType())))
					.collect(Collectors.toSet());

			metaDataCache = new InvoiceMetaDataResponse(invoiceTypes, statusCodes, lineAmountTypes);

			redisTemplate.opsForValue().set(RedisKeys.INVOICE_METADATA, metaDataCache, RedisKeys.CONSTANT_DURATION);
		}

		return metaDataCache;
	}

	/**
	 * Retrieves all invoices for the current organization.
	 *
	 * @return A list of {@link InvoiceListResponse}
	 */
	public List<InvoiceListResponse> getAllInvoicesByCurrentOrganization() {
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

		List<Invoice> invoices = invoiceRepository.findAllByOrganizationId(currentOrganization.getId());

		return invoices.stream().map(inv -> {
			Contact c = inv.getContact();
			boolean isCust = c != null && Boolean.TRUE.equals(c.getIsCustomer());
			boolean isSupp = c != null && Boolean.TRUE.equals(c.getIsSupplier());
			String contactType = isCust && isSupp ? "BT" : isCust ? "CT" : isSupp ? "SP" : null;

			String typeRaw = inv.getType() != null ? inv.getType().getType().toUpperCase() : "";
			String type = (typeRaw.contains("SUPPLIER") || typeRaw.contains("PAYABLE") || typeRaw.contains("BILL"))
					? "SUPPLIER"
					: "CUSTOMER";
			String typeName = type.equals("SUPPLIER") ? "Supplier Invoice" : "Customer Invoice";

			return new InvoiceListResponse(
					inv.getInvoiceId(),
					inv.getInvoiceNumber(),
					type,
					typeName,
					c != null ? c.getName() : "Unknown Contact",
					contactType,
					inv.getDate(),
					inv.getDueDate(),
					inv.getStatus(),
					inv.getGrandTotal(),
					inv.getReference());
		}).collect(Collectors.toList());
	}

	/**
	 * Retrieves detailed information for a single invoice belonging to the current organization.
	 *
	 * @param invoiceId The invoice UUID
	 * @return The detailed {@link InvoiceDetailResponse}
	 */
	public InvoiceDetailResponse getInvoiceDetail(UUID invoiceId) {
		final Organization currentOrganization = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

		Invoice invoice = invoiceRepository.findByInvoiceIdAndOrganizationId(invoiceId, currentOrganization.getId())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_INVOICE));

		Contact c = invoice.getContact();
		boolean isCust = c != null && Boolean.TRUE.equals(c.getIsCustomer());
		boolean isSupp = c != null && Boolean.TRUE.equals(c.getIsSupplier());
		String contactType = isCust && isSupp ? "BT" : isCust ? "CT" : isSupp ? "SP" : null;

		String typeRaw = invoice.getType() != null ? invoice.getType().getType().toUpperCase() : "";
		String type = (typeRaw.contains("SUPPLIER") || typeRaw.contains("PAYABLE") || typeRaw.contains("BILL"))
				? "SUPPLIER"
				: "CUSTOMER";
		String typeName = type.equals("SUPPLIER") ? "Supplier Invoice" : "Customer Invoice";

		List<InvoiceDetailResponse.LineItemDetail> lineItems = new ArrayList<>();
		if (invoice.getLineItems() != null) {
			lineItems = invoice.getLineItems().stream().map(li -> new InvoiceDetailResponse.LineItemDetail(
					li.getLineItemId(),
					li.getItemCode(),
					li.getItemName(),
					li.getDescription(),
					li.getQuantity(),
					li.getUnitAmount(),
					li.getLineAmount(),
					li.getAccountCode(),
					li.getTaxType(),
					li.getTaxAmount(),
					li.getDiscountRate(),
					li.getTotal())).collect(Collectors.toList());
		}

		String orgDisplayName = currentOrganization.getDisplayName() != null && !currentOrganization.getDisplayName().isBlank()
				? currentOrganization.getDisplayName().trim()
				: currentOrganization.getLegalName();
		String orgLegalName = currentOrganization.getLegalName() != null && !currentOrganization.getLegalName().isBlank()
				? currentOrganization.getLegalName().trim()
				: null;
		String orgPhone = formatPrimaryPhone(currentOrganization.getPhoneNo());
		String orgAddress = formatOrganizationAddress(currentOrganization.getAddresses());
		String orgWebsite = currentOrganization.getWebsite() != null && !currentOrganization.getWebsite().isBlank()
				? currentOrganization.getWebsite().trim()
				: null;

		String contactPhone = c != null ? formatPrimaryPhone(c.getPhoneNo()) : null;
		String contactAddress = c != null ? formatContactAddress(c.getAddress()) : null;

		return new InvoiceDetailResponse(
				invoice.getInvoiceId(),
				invoice.getInvoiceNumber(),
				type,
				typeName,
				orgDisplayName,
				orgLegalName,
				currentOrganization.getEmail(),
				orgPhone,
				orgWebsite,
				orgAddress,
				null,
				c != null ? c.getId() : null,
				c != null ? c.getName() : "Unknown Contact",
				c != null ? c.getFirstName() : null,
				c != null ? c.getLastName() : null,
				c != null ? c.getEmailAddress() : null,
				contactPhone,
				contactAddress,
				c != null ? c.getAccountNumber() : null,
				contactType,
				invoice.getDate(),
				invoice.getDueDate(),
				invoice.getLineAmountTypes(),
				invoice.getStatus(),
				invoice.getReference(),
				invoice.getNote(),
				invoice.getLogoMode(),
				invoice.getCustomLogo(),
				invoice.getSubTotal(),
				invoice.getTotalTax(),
				invoice.getGrandTotal(),
				lineItems);
	}

	private static void applyInvoiceLogo(Invoice invoice, String rawLogoMode, String rawCustomLogo) {
		String mode = (rawLogoMode != null && !rawLogoMode.isBlank())
				? rawLogoMode.trim().toUpperCase()
				: "MERRA";
		if (!Set.of("MERRA", "ORGANIZATION", "CUSTOM", "NONE").contains(mode)) {
			throw new IllegalArgumentException("Invalid invoice logo mode: " + mode);
		}
		invoice.setLogoMode(mode);
		if ("CUSTOM".equals(mode)) {
			String trimmedLogo = rawCustomLogo != null ? rawCustomLogo.trim() : null;
			if (trimmedLogo == null || trimmedLogo.isBlank()) {
				throw new IllegalArgumentException("Custom logo image data is required when logoMode is CUSTOM.");
			}
			if (!trimmedLogo.startsWith("data:image/")) {
				throw new IllegalArgumentException("Custom logo must be a valid base64 image data URL.");
			}
			if (trimmedLogo.length() > 3_000_000) {
				throw new IllegalArgumentException("Custom logo image exceeds maximum allowed size.");
			}
			invoice.setCustomLogo(trimmedLogo);
		} else {
			invoice.setCustomLogo(null);
		}
	}

	private static String formatPrimaryPhone(Set<PhoneDetailsEmb> phones) {
		if (phones == null || phones.isEmpty()) {
			return null;
		}
		PhoneDetailsEmb selected = phones.stream()
				.filter(p -> p != null && p.getPhoneNumber() != null && !p.getPhoneNumber().isBlank())
				.filter(p -> Boolean.TRUE.equals(p.getIsDefault()))
				.findFirst()
				.orElseGet(() -> phones.stream()
						.filter(p -> p != null && p.getPhoneNumber() != null && !p.getPhoneNumber().isBlank())
						.findFirst()
						.orElse(null));
		if (selected == null) {
			return null;
		}
		StringBuilder sb = new StringBuilder();
		if (selected.getPhoneCountryCode() != null && !selected.getPhoneCountryCode().isBlank()) {
			String cc = selected.getPhoneCountryCode().trim();
			sb.append(cc.startsWith("+") ? cc : "+" + cc).append(" ");
		}
		if (selected.getPhoneAreaCode() != null && !selected.getPhoneAreaCode().isBlank()) {
			sb.append("(").append(selected.getPhoneAreaCode().trim()).append(") ");
		}
		sb.append(selected.getPhoneNumber().trim());
		return sb.toString().trim();
	}

	private static String formatOrganizationAddress(List<OrganizationAddresses> addresses) {
		if (addresses == null || addresses.isEmpty()) {
			return null;
		}
		OrganizationAddresses addr = addresses.get(0);
		if (addr == null) {
			return null;
		}
		List<String> parts = new ArrayList<>();
		if (addr.getAddresses() != null) {
			addr.getAddresses().values().stream()
					.filter(v -> v != null && !v.isBlank())
					.map(String::trim)
					.forEach(parts::add);
		}
		if (addr.getCity() != null && !addr.getCity().isBlank()) {
			parts.add(addr.getCity().trim());
		}
		if (addr.getPostalCode() != null && !addr.getPostalCode().isBlank()) {
			parts.add(addr.getPostalCode().trim());
		}
		if (addr.getCountry() != null && !addr.getCountry().isBlank()) {
			parts.add(addr.getCountry().trim());
		}
		return parts.isEmpty() ? null : String.join(", ", parts);
	}

	private static String formatContactAddress(List<ContactAddressEmb> addresses) {
		if (addresses == null || addresses.isEmpty()) {
			return null;
		}
		return addresses.stream()
				.filter(a -> a != null && a.getAddress() != null && !a.getAddress().isBlank())
				.map(a -> a.getAddress().trim())
				.findFirst()
				.orElse(null);
	}
}
