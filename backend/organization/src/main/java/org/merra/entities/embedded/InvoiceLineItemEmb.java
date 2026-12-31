package org.merra.entities.embedded;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * JSONB snapshot of a selected (and optionally adjusted) line item stored inside {@code app.invoice.line_items}.
 */
public class InvoiceLineItemEmb implements Serializable {

	private UUID lineItemId;
	private String itemCode;
	private String itemName;
	private String description;
	private Double quantity;
	private Double unitAmount;
	private String accountCode;
	private Double lineAmount;
	private String taxType;
	private BigDecimal taxAmount;
	private Integer discountRate;
	private BigDecimal total;

	public static List<LineItemByAccountCodeEmb> groupByAccountCode(List<InvoiceLineItemEmb> lineItems) {
		if (lineItems == null || lineItems.isEmpty()) {
			return Collections.emptyList();
		}
		Map<String, List<InvoiceLineItemEmb>> grouped = lineItems.stream()
				.filter(lt -> lt != null && lt.getAccountCode() != null && !lt.getAccountCode().isBlank())
				.collect(Collectors.groupingBy(
						InvoiceLineItemEmb::getAccountCode,
						LinkedHashMap::new,
						Collectors.toList()));

		List<LineItemByAccountCodeEmb> response = new ArrayList<>(grouped.size());
		grouped.forEach((code, items) -> response.add(new LineItemByAccountCodeEmb(code, items.size(), items)));
		return response;
	}

	public InvoiceLineItemEmb() {
	}

	public InvoiceLineItemEmb(
			UUID lineItemId,
			String itemCode,
			String itemName,
			String description,
			Double quantity,
			Double unitAmount,
			String accountCode,
			Double lineAmount,
			String taxType,
			BigDecimal taxAmount,
			Integer discountRate,
			BigDecimal total) {
		this.lineItemId = lineItemId;
		this.itemCode = itemCode;
		this.itemName = itemName;
		this.description = description;
		this.quantity = quantity;
		this.unitAmount = unitAmount;
		this.accountCode = accountCode;
		this.lineAmount = lineAmount;
		this.taxType = taxType;
		this.taxAmount = taxAmount;
		this.discountRate = discountRate;
		this.total = total;
	}

	public UUID getLineItemId() {
		return lineItemId;
	}

	public void setLineItemId(UUID lineItemId) {
		this.lineItemId = lineItemId;
	}

	public String getItemCode() {
		return itemCode;
	}

	public void setItemCode(String itemCode) {
		this.itemCode = itemCode;
	}

	public String getItemName() {
		return itemName;
	}

	public void setItemName(String itemName) {
		this.itemName = itemName;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Double getQuantity() {
		return quantity;
	}

	public void setQuantity(Double quantity) {
		this.quantity = quantity;
	}

	public Double getUnitAmount() {
		return unitAmount;
	}

	public void setUnitAmount(Double unitAmount) {
		this.unitAmount = unitAmount;
	}

	public String getAccountCode() {
		return accountCode;
	}

	public void setAccountCode(String accountCode) {
		this.accountCode = accountCode;
	}

	public Double getLineAmount() {
		return lineAmount;
	}

	public void setLineAmount(Double lineAmount) {
		this.lineAmount = lineAmount;
	}

	public String getTaxType() {
		return taxType;
	}

	public void setTaxType(String taxType) {
		this.taxType = taxType;
	}

	public BigDecimal getTaxAmount() {
		return taxAmount;
	}

	public void setTaxAmount(BigDecimal taxAmount) {
		this.taxAmount = taxAmount;
	}

	public Integer getDiscountRate() {
		return discountRate;
	}

	public void setDiscountRate(Integer discountRate) {
		this.discountRate = discountRate;
	}

	public BigDecimal getTotal() {
		return total;
	}

	public void setTotal(BigDecimal total) {
		this.total = total;
	}
}
