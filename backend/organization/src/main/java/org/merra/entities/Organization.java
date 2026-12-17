package org.merra.entities;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.merra.embedded.PhoneDetailsEmb;
import org.merra.entities.embedded.ExternalLinksEmb;
import org.merra.entities.embedded.FinancialYearEmb;
import org.merra.entities.embedded.EOrganizationAddresses;
import org.merra.entities.embedded.PaymentTermsEmb;
import org.merra.enums.StatusEn;
import org.merra.multitenancy.TenantResolver;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Entity
@Table(name = "organization")
public class Organization {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "profile_image")
	private String logo;

	@OneToMany(cascade = CascadeType.ALL, mappedBy = "organization", fetch = FetchType.LAZY)
	private Set<Contact> contacts;

	@OneToMany(cascade = CascadeType.ALL, mappedBy = "organization", fetch = FetchType.LAZY)
	private Set<Account> accounts;

	@Column(name = "display_name", nullable = false, unique = true)
	@NotBlank(message = "displayName attribute cannot be blank.")
	@Size(min = 3, max = 100, message = "displayName attribute must be between 3 and 100 characters.")
	private String displayName;

	// The official legal name or trading name of the business
	@Column(name = "legal_name", nullable = false)
	@NotBlank(message = "legalName attribute cannot be blank.")
	@Size(min = 3, max = 200, message = "legalName attribute must be between 3 and 200 characters.")
	private String legalName;

	@Column(name = "organization_description")
	private String organizationDescription;

	// e.g., "US", "AU", "NZ", "GB"
	@Column(nullable = false)
	@NotNull(message = "country attribute cannot be null.")
	private String country;

	@Column(name = "default_currency", nullable = false)
	@NotNull(message = "defaultCurrency attribute cannot be null.")
	private String defaultCurrency;

	@ManyToOne(cascade = CascadeType.ALL)
	@JoinColumn(name = "organization_type", nullable = false)
	@NotNull(message = "organizationType attribute cannot be null.")
	private OrganizationType organizationType;

	/* Contact Details */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "phone_no", columnDefinition = "jsonb", nullable = true)
	private LinkedHashSet<PhoneDetailsEmb> phoneNo;

	@Column(name = "email", nullable = false)
	@NotBlank(message = "Email is mandatory")
	@Email(message = "Email attribute should be valid")
	private String email;

	private String website;

	@NotBlank(message = "timeZone attribute is required.")
	@Column(name = "time_zone")
	private String timeZone;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "financial_year", columnDefinition = "jsonb")
	private FinancialYearEmb financialYear;

	@OneToMany(cascade = CascadeType.ALL, mappedBy = "organization", fetch = FetchType.EAGER, orphanRemoval = true)
	private List<OrganizationAddresses> addresses;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "external_links", columnDefinition = "jsonb", nullable = true)
	private Set<ExternalLinksEmb> externalLinks;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "payment_terms", columnDefinition = "jsonb")
	@NotNull(message = "paymentTerms attribute cannot be null.")
	private PaymentTermsEmb paymentTerms;

	@Column(name = "created_date", nullable = false)
	private LocalDate createdDate = LocalDate.now();

	// By default when an organization is created, it has an active subscription
	@Column(name = "active_subscription", nullable = false)
	private Boolean activeSubscription = true;

	@Column(name = "status", nullable = false)
	@Enumerated(EnumType.STRING)
	private StatusEn status = StatusEn.ACTIVE_ACCOUNT;

	@Column(name = "schema_name", unique = true, nullable = false, length = 63)
	private String schemaName;

	@Column(name = "invoice_reminders_enabled", nullable = false)
	private Boolean invoiceRemindersEnabled = Boolean.TRUE;

	@Column(name = "invoice_reminder_days_before", nullable = false)
	private Integer invoiceReminderDaysBefore = 3;

	@PrePersist
	protected void onPrePersist() {
		if (this.id == null) {
			this.id = UUID.randomUUID();
		}
		if (this.schemaName == null) {
			this.schemaName = TenantResolver.toSchemaName(this.id);
		}
	}

	public void setId(UUID id) {
		this.id = id;
		if (id != null && this.schemaName == null) {
			this.schemaName = TenantResolver.toSchemaName(id);
		}
	}

	public String getSchemaName() {
		return schemaName;
	}

	public void setSchemaName(String schemaName) {
		this.schemaName = schemaName;
	}

	public void setStatus(StatusEn status) {
		if (status != null) {
			this.status = status;
		} else {
			this.status = StatusEn.ACTIVE_ACCOUNT;
		}
	}

	public void setActiveSubscription(Boolean isActiveSubscription) {
		this.activeSubscription = isActiveSubscription == null || isActiveSubscription;
	}

	public Set<Contact> getContacts() {
		return contacts;
	}

	public void setContacts(Set<Contact> contacts) {
		this.contacts = contacts;
	}

	public Set<Account> getAccounts() {
		return accounts;
	}

	public void setAccounts(Set<Account> accounts) {
		this.accounts = accounts;
	}

	public void setBasicInformation(String displayName,
			OrganizationType type,
			String email,
			String country,
			FinancialYearEmb financialYear,
			String currency) {
		this.setDisplayName(displayName);
		this.setLegalName(displayName);
		this.setOrganizationType(type);
		this.setEmail(email);
		this.setCountry(country);
		this.setFinancialYear(financialYear);
		this.setDefaultCurrency(currency);
	}

	public void setContactDetails(
			String countryCode,
			String defaultCurrency,
			Set<EOrganizationAddresses> address,
			LinkedHashSet<PhoneDetailsEmb> phones,
			String email,
			String website,
			Set<ExternalLinksEmb> externalLinks) {
		this.setCountry(countryCode);
		this.setDefaultCurrency(defaultCurrency);
		this.setPhoneNo(phones);
		this.setEmail(email);
		this.setWebsite(website);
		this.setExternalLinks(externalLinks);
	}

	public Organization() {
	}

	public List<OrganizationAddresses> getAddresses() {
		return addresses;
	}

	public void setAddresses(List<OrganizationAddresses> addresses) {
		this.addresses = addresses;
	}

	public UUID getId() {
		return id;
	}

	public String getLogo() {
		return logo;
	}

	public void setLogo(String logo) {
		this.logo = logo;
	}

	public String getDisplayName() {
		return displayName;
	}

	public void setDisplayName(String displayName) {
		this.displayName = displayName;
	}

	public String getLegalName() {
		return legalName;
	}

	public void setLegalName(String legalName) {
		this.legalName = legalName;
	}

	public String getOrganizationDescription() {
		return organizationDescription;
	}

	public void setOrganizationDescription(String organizationDescription) {
		this.organizationDescription = organizationDescription;
	}

	public String getCountry() {
		return country;
	}

	public void setCountry(String country) {
		this.country = country;
	}

	public String getDefaultCurrency() {
		return defaultCurrency;
	}

	public void setDefaultCurrency(String defaultCurrency) {
		this.defaultCurrency = defaultCurrency;
	}

	public OrganizationType getOrganizationType() {
		return organizationType;
	}

	public void setOrganizationType(OrganizationType organizationType) {
		this.organizationType = organizationType;
	}

	public LinkedHashSet<PhoneDetailsEmb> getPhoneNo() {
		return phoneNo;
	}

	public void setPhoneNo(LinkedHashSet<PhoneDetailsEmb> phoneNo) {
		this.phoneNo = phoneNo;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getWebsite() {
		return website;
	}

	public void setWebsite(String website) {
		this.website = website;
	}

	public String getTimeZone() {
		return timeZone;
	}

	public void setTimeZone(String timeZone) {
		this.timeZone = timeZone;
	}

	public FinancialYearEmb getFinancialYear() {
		return financialYear;
	}

	public void setFinancialYear(FinancialYearEmb financialYear) {
		this.financialYear = financialYear;
	}

	public Set<ExternalLinksEmb> getExternalLinks() {
		return externalLinks;
	}

	public void setExternalLinks(Set<ExternalLinksEmb> externalLinks) {
		this.externalLinks = externalLinks;
	}

	public PaymentTermsEmb getPaymentTerms() {
		return paymentTerms;
	}

	public void setPaymentTerms(PaymentTermsEmb paymentTerms) {
		this.paymentTerms = paymentTerms;
	}

	public LocalDate getCreatedDate() {
		return createdDate;
	}

	public void setCreatedDate(LocalDate createdDate) {
		this.createdDate = createdDate;
	}

	public Boolean getActiveSubscription() {
		return activeSubscription;
	}

	public StatusEn getStatus() {
		return status;
	}

	public Boolean getInvoiceRemindersEnabled() {
		return invoiceRemindersEnabled;
	}

	public void setInvoiceRemindersEnabled(Boolean invoiceRemindersEnabled) {
		this.invoiceRemindersEnabled = invoiceRemindersEnabled == null ? Boolean.TRUE : invoiceRemindersEnabled;
	}

	public Integer getInvoiceReminderDaysBefore() {
		return invoiceReminderDaysBefore;
	}

	public void setInvoiceReminderDaysBefore(Integer invoiceReminderDaysBefore) {
		this.invoiceReminderDaysBefore = invoiceReminderDaysBefore == null ? 3 : invoiceReminderDaysBefore;
	}

}
