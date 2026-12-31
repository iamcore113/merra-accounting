package org.merra.entities;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Organization-scoped catalog of predefined line items used when creating or editing invoices.
 */
@Entity
@Table(name = "line_item")
public class LineItem {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "organization_id", nullable = false, referencedColumnName = "id")
	@NotNull(message = "Organization cannot be null")
	private Organization organization;

	/**
	 * Optional SKU / short item code (e.g., "WEB-01", "SKU-104") used to quickly identify
	 * and search a predefined product or service. When provided, it must be unique
	 * (case-insensitive) within the organization.
	 */
	@Column(name = "item_code", length = 50)
	private String itemCode;

	@Column(name = "name", nullable = false, length = 150)
	@NotBlank(message = "Item name cannot be blank")
	private String name;

	@Column(name = "lineitem_description", nullable = false)
	@NotBlank(message = "Description cannot be blank")
	private String description;

	@Column(name = "quantity", nullable = false, precision = 10, scale = 2)
	@NotNull(message = "Quantity cannot be null")
	private BigDecimal quantity;

	@Column(name = "unit_amount", nullable = false, precision = 19, scale = 2)
	@NotNull(message = "Unit amount cannot be null")
	private BigDecimal unitAmount;

	@Column(name = "account_code", nullable = false, length = 100)
	@NotBlank(message = "Account code cannot be blank")
	private String accountCode;

	@Column(name = "created_at", nullable = false)
	private OffsetDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private OffsetDateTime updatedAt;

	public LineItem() {
	}

	public LineItem(
			Organization organization,
			String itemCode,
			String name,
			String description,
			BigDecimal quantity,
			BigDecimal unitAmount,
			String accountCode) {
		this.organization = organization;
		this.itemCode = itemCode;
		this.name = name;
		this.description = description;
		this.quantity = quantity;
		this.unitAmount = unitAmount;
		this.accountCode = accountCode;
	}

	@PrePersist
	protected void onCreate() {
		OffsetDateTime now = OffsetDateTime.now();
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		this.updatedAt = now;
	}

	@PreUpdate
	protected void onUpdate() {
		this.updatedAt = OffsetDateTime.now();
	}

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public Organization getOrganization() {
		return organization;
	}

	public void setOrganization(Organization organization) {
		this.organization = organization;
	}

	public String getItemCode() {
		return itemCode;
	}

	public void setItemCode(String itemCode) {
		this.itemCode = itemCode;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public void setQuantity(BigDecimal quantity) {
		this.quantity = quantity;
	}

	public BigDecimal getUnitAmount() {
		return unitAmount;
	}

	public void setUnitAmount(BigDecimal unitAmount) {
		this.unitAmount = unitAmount;
	}

	public String getAccountCode() {
		return accountCode;
	}

	public void setAccountCode(String accountCode) {
		this.accountCode = accountCode;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}
}
