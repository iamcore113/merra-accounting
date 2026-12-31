package org.merra.repositories.projections;

import java.util.UUID;

import org.merra.entities.embedded.PaymentTermsEmb;

public interface ContactsByOrganizationSelection {
	String getOrganizationName();
	UUID getId();
	String getName();
	String getAccountNumber();
	String getEmailAddress();
	String getCcEmail();
	Boolean getIsSupplier();
	Boolean getIsCustomer();
	String getContactStatus();
	Boolean getIsTenant();
	UUID getCounterPartyId();
	String getCounterPartyName();
	String getCounterpartyKey();
	Boolean getExcludeFromInvoiceReminders();
	PaymentTermsEmb getPaymentTerms();
}
