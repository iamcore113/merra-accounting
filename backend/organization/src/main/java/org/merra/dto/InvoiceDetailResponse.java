package org.merra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record InvoiceDetailResponse(
		UUID id,
		String invoiceNumber,
		String type,
		String typeName,
		String organizationName,
		String organizationLegalName,
		String organizationEmail,
		String organizationPhone,
		String organizationWebsite,
		String organizationAddress,
		String organizationTaxNumber,
		UUID contactId,
		String contactName,
		String contactFirstName,
		String contactLastName,
		String contactEmail,
		String contactPhone,
		String contactAddress,
		String contactAccountNumber,
		String contactTypeInitials,
		LocalDate date,
		LocalDate dueDate,
		String lineAmountTypes,
		String status,
		String reference,
		String note,
		String logoMode,
		String customLogo,
		Double subTotal,
		BigDecimal totalTax,
		BigDecimal grandTotal,
		List<LineItemDetail> lineItems) {

	public record LineItemDetail(
			UUID lineItemId,
			String itemCode,
			String itemName,
			String description,
			Double quantity,
			Double unitAmount,
			Double lineAmount,
			String accountCode,
			String taxType,
			BigDecimal taxAmount,
			Integer discountRate,
			BigDecimal total) {
	}
}
