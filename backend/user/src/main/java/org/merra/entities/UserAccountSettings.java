package org.merra.entities;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;

/**
 * Represents user-level account settings persisted in {@code user_account_settings}.
 *
 * <p>
 * <strong>Status:</strong> This entity/service is currently dormant and is not being used
 * in any business logic, but may be subject to a major update in the future.
 * </p>
 */
@Entity
@Table(name = "user_account_settings")
public class UserAccountSettings {
	@Id @GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "user_setting_id", nullable = false, unique = true)
	private UUID userSettingId;
	
	@OneToOne(cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	@NotNull(message = "userAccount cannot be null.")
	@JoinColumn(name = "user_account", nullable = false, unique = true)
	private UserAccount userAccount;
	
	/**
	 * This column by default is set to true.
	 * By setting this to true, users are automatically accepted
	 * when invited to an organization
	 */
	@Column(name = "auto_accept_invitation", nullable = false)
	private Boolean autoAcceptInvitation = true;

	@Column(name = "email_change")
	private LocalDate emailChange;

	public LocalDate getEmailChange() {
		return emailChange;
	}

	public void setEmailChange(LocalDate emailChange) {
		this.emailChange = emailChange;
	}

	public UserAccountSettings() {
	}

	public UserAccountSettings(@NotNull(message = "userAccount cannot be null.") UserAccount userAccount) {
		this.userAccount = userAccount;
		this.autoAcceptInvitation = true;
	}

	public UUID getUserSettingId() {
		return userSettingId;
	}

	public UserAccount getUserAccount() {
		return userAccount;
	}

	public void setUserAccount(UserAccount userAccount) {
		this.userAccount = userAccount;
	}

	public Boolean getAutoAcceptInvitation() {
		return autoAcceptInvitation;
	}

	public void setAutoAcceptInvitation(Boolean autoAcceptInvitation) {
		this.autoAcceptInvitation = autoAcceptInvitation;
	}

	
}
