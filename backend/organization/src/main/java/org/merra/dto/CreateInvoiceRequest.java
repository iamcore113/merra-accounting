package org.merra.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.merra.validation.annotation.ValidateInvoice;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@ValidateInvoice
public record CreateInvoiceRequest(
		UUID invoiceType,
		UUID contact,
		@Pattern(regexp = "^[A-Z](?:[A-Z]|_[A-Z])*$", message = "Invalid value for lineAmountType component.") String lineAmountType,
		@Valid List<LineItems> lineItems,
		LocalDate date,
		@FutureOrPresent(message = "Invalid value for dueDate component.") @DateTimeFormat(iso = ISO.DATE) LocalDate dueDate,
		String status,
		Boolean taxEligible,
		String reference,
		String invoiceNumber,
		@Size(max = 2000, message = "Note must not exceed 2000 characters.") String note,
		String logoMode,
		String customLogo) {
	public CreateInvoiceRequest(
			UUID invoiceType,
			UUID contact,
			String lineAmountType,
			List<LineItems> lineItems,
			LocalDate date,
			LocalDate dueDate,
			String status,
			Boolean taxEligible,
			String reference,
			String invoiceNumber) {
		this(invoiceType, contact, lineAmountType, lineItems, date, dueDate, status, taxEligible, reference,
				invoiceNumber, null, null, null);
	}
	public CreateInvoiceRequest(
			UUID invoiceType,
			UUID contact,
			String lineAmountType,
			List<LineItems> lineItems,
			LocalDate date,
			LocalDate dueDate,
			String status,
			Boolean taxEligible,
			String reference,
			String invoiceNumber,
			String note) {
		this(invoiceType, contact, lineAmountType, lineItems, date, dueDate, status, taxEligible, reference,
				invoiceNumber, note, null, null);
	}
	public CreateInvoiceRequest {
		if (lineItems == null || lineItems.isEmpty()) {
			throw new IllegalArgumentException("lineItems component cannot be empty.");
		}
		if (invoiceType == null) {
			throw new IllegalArgumentException("invoiceType component cannot be null or blank.");
		}
		if (contact == null || contact.toString().isBlank()) {
			throw new IllegalArgumentException("contact component cannot be blank.");
		}
		if (lineAmountType == null || lineAmountType.isBlank()) {
			throw new IllegalArgumentException("lineAmountType component cannot be null or blank.");
		}
		if (dueDate != null && dueDate.isBefore(LocalDate.now())) {
			throw new IllegalArgumentException("dueDate component must be a future date.");
		}
		if (date != null && dueDate != null && dueDate.isBefore(date)) {
			throw new IllegalArgumentException("dueDate cannot be earlier than issue date.");
		}
		if (status == null || status.isBlank()) {
			throw new IllegalArgumentException("status component cannot be null or blank.");
		}
		if (taxEligible == null) {
			taxEligible = true;
		}
	}

	public record LineItems(
			UUID lineItemId,
			String description,
			@DecimalMin("1.0") @Digits(fraction = 2, integer = 8) Double quantity,
			@DecimalMin("0.0") @Digits(fraction = 2, integer = 10) Double unitAmount,
			String accountCode,
			String overrideTaxType,
			Integer discountRate) {

		public LineItems {
			if (discountRate == null) {
				discountRate = 0;
			}
		}
	}
}
