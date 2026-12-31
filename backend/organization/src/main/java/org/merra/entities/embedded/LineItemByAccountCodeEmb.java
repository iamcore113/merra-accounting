package org.merra.entities.embedded;

import java.util.List;

public class LineItemByAccountCodeEmb {
	private String accountCode;
	private int total;
	private List<InvoiceLineItemEmb> lineItems;

	public String getAccountCode() {
		return accountCode;
	}

	public int getTotal() {
		return total;
	}

	public List<InvoiceLineItemEmb> getLineItems() {
		return lineItems;
	}

	public void setAccountCode(String accountCode) {
		this.accountCode = accountCode;
	}

	public void setTotal(int total) {
		this.total = total;
	}

	public void setLineItems(List<InvoiceLineItemEmb> lineItems) {
		this.lineItems = lineItems;
	}

	public LineItemByAccountCodeEmb() {
	}

	public LineItemByAccountCodeEmb(String accountCode, int total, List<InvoiceLineItemEmb> lineItems) {
		this.accountCode = accountCode;
		this.total = total;
		this.lineItems = lineItems;
	}
}
