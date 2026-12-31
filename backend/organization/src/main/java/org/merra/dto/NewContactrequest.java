package org.merra.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;

@JsonIgnoreProperties(ignoreUnknown = true)
public record NewContactrequest(
        String name,
        String firstName,
        String lastName,
        String emailAddress,
        @Email(message = "CC email address must be valid") String ccEmail,
        String accountNumber,
        Boolean isSupplier,
        Boolean isCustomer,
        String taxNumber,
        String companyNumber,
        String contactStatus,
        Boolean isTenant,
        String counterpartyKey,
        Boolean excludeFromInvoiceReminders,
        PaymentTermsDto paymentTerms) {

    public NewContactrequest(
            String name,
            String firstName,
            String lastName,
            String emailAddress,
            String ccEmail,
            String accountNumber,
            Boolean isSupplier,
            Boolean isCustomer,
            String taxNumber,
            String companyNumber,
            String contactStatus,
            Boolean isTenant,
            String counterpartyKey,
            Boolean excludeFromInvoiceReminders) {
        this(name, firstName, lastName, emailAddress, ccEmail, accountNumber, isSupplier, isCustomer,
                taxNumber, companyNumber, contactStatus, isTenant, counterpartyKey, excludeFromInvoiceReminders, null);
    }

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public NewContactrequest(
            @JsonProperty("name") String name,
            @JsonProperty("firstName") String firstName,
            @JsonProperty("lastName") String lastName,
            @JsonProperty("emailAddress") String emailAddress,
            @JsonProperty("ccEmail") String ccEmail,
            @JsonProperty("accountNumber") String accountNumber,
            @JsonProperty("isSupplier") Boolean isSupplier,
            @JsonProperty("isCustomer") Boolean isCustomer,
            @JsonProperty("taxNumber") String taxNumber,
            @JsonProperty("companyNumber") String companyNumber,
            @JsonProperty("contactStatus") String contactStatus,
            @JsonProperty("isTenant") Boolean isTenant,
            @JsonProperty("counterpartyKey") String counterpartyKey,
            @JsonProperty("excludeFromInvoiceReminders") Boolean excludeFromInvoiceReminders,
            @JsonProperty("paymentTerms") PaymentTermsDto paymentTerms) {
        this.name = (name != null && !name.isBlank()) ? name.trim() : null;
        this.firstName = (firstName != null && !firstName.isBlank()) ? firstName.trim() : null;
        this.lastName = (lastName != null && !lastName.isBlank()) ? lastName.trim() : null;
        this.emailAddress = (emailAddress != null && !emailAddress.isBlank()) ? emailAddress.trim() : null;
        this.ccEmail = (ccEmail != null && !ccEmail.isBlank()) ? ccEmail.trim() : null;
        this.accountNumber = (accountNumber != null && !accountNumber.isBlank()) ? accountNumber.trim() : null;
        this.isSupplier = isSupplier != null ? isSupplier : Boolean.FALSE;
        this.isCustomer = isCustomer != null ? isCustomer : Boolean.FALSE;
        this.taxNumber = (taxNumber != null && !taxNumber.isBlank()) ? taxNumber.trim() : null;
        this.companyNumber = (companyNumber != null && !companyNumber.isBlank()) ? companyNumber.trim() : null;
        this.contactStatus = (contactStatus != null && !contactStatus.isBlank()) ? contactStatus.trim() : "ACTIVE";
        this.isTenant = isTenant != null ? isTenant : Boolean.FALSE;
        this.counterpartyKey = (counterpartyKey != null && !counterpartyKey.isBlank()) ? counterpartyKey.trim() : null;
        this.excludeFromInvoiceReminders = Boolean.TRUE.equals(excludeFromInvoiceReminders);
        this.paymentTerms = paymentTerms;
    }
}
