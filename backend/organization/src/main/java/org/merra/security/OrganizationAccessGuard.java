package org.merra.security;

import java.util.Collection;

import org.merra.utilities.InvoiceConstants;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Domain-level authorization helper for enforcing privilege checks that depend on
 * transaction type (Sales vs. Purchases), status transitions (Draft vs. Approve/Void),
 * or contact direction (Customer vs. Supplier).
 */
@Component("orgAccess")
public class OrganizationAccessGuard {

	private final ObjectProvider<RoleHierarchy> roleHierarchyProvider;

	public OrganizationAccessGuard(ObjectProvider<RoleHierarchy> roleHierarchyProvider) {
		this.roleHierarchyProvider = roleHierarchyProvider;
	}

	public void checkInvoiceWrite(boolean isSupplierInvoice, String targetStatus) {
		String normalizedStatus = targetStatus != null ? targetStatus.trim().toUpperCase() : InvoiceConstants.INVOICE_STATUS_DRAFT;
		String requiredAuthority;
		if (InvoiceConstants.INVOICE_STATUS_DRAFT.equals(normalizedStatus)) {
			requiredAuthority = isSupplierInvoice
					? OrganizationPrivilege.PURCHASES_DRAFT
					: OrganizationPrivilege.SALES_DRAFT;
		} else if (InvoiceConstants.INVOICE_STATUS_VOIDED.equals(normalizedStatus)) {
			requiredAuthority = isSupplierInvoice
					? OrganizationPrivilege.PURCHASES_VOID
					: OrganizationPrivilege.SALES_VOID;
		} else if (InvoiceConstants.INVOICE_STATUS_DELETED.equals(normalizedStatus)) {
			requiredAuthority = isSupplierInvoice
					? OrganizationPrivilege.PURCHASES_DELETE
					: OrganizationPrivilege.SALES_DELETE;
		} else {
			requiredAuthority = isSupplierInvoice
					? OrganizationPrivilege.PURCHASES_APPROVE
					: OrganizationPrivilege.SALES_APPROVE;
		}
		requireAuthority(requiredAuthority, "Insufficient privileges to "
				+ (InvoiceConstants.INVOICE_STATUS_DRAFT.equals(normalizedStatus) ? "save draft " : "approve/update ")
				+ (isSupplierInvoice ? "supplier bill." : "customer invoice."));
	}

	public void checkInvoiceDelete(boolean isSupplierInvoice) {
		String requiredAuthority = isSupplierInvoice
				? OrganizationPrivilege.PURCHASES_DELETE
				: OrganizationPrivilege.SALES_DELETE;
		requireAuthority(requiredAuthority, "Insufficient privileges to delete "
				+ (isSupplierInvoice ? "supplier bill." : "customer invoice."));
	}

	public void checkContactWrite(boolean isCustomer, boolean isSupplier) {
		if (hasAuthority(OrganizationPrivilege.CONTACT_WRITE)) {
			return;
		}
		if (isCustomer && isSupplier) {
			if (hasAuthority(OrganizationPrivilege.CONTACT_CUSTOMER_WRITE)
					&& hasAuthority(OrganizationPrivilege.CONTACT_SUPPLIER_WRITE)) {
				return;
			}
			throw new AccessDeniedException("Insufficient privileges to manage dual customer/supplier contacts.");
		}
		if (isCustomer) {
			requireAuthority(OrganizationPrivilege.CONTACT_CUSTOMER_WRITE,
					"Insufficient privileges to manage customer contacts.");
			return;
		}
		if (isSupplier) {
			requireAuthority(OrganizationPrivilege.CONTACT_SUPPLIER_WRITE,
					"Insufficient privileges to manage supplier contacts.");
			return;
		}
		throw new AccessDeniedException("Insufficient privileges to manage general contacts.");
	}

	public void checkInvoiceRemindersRead() {
		requireAuthority(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ,
				"Only organization Administrators and Standard members can view invoice reminder settings.");
	}

	public void checkInvoiceRemindersManage() {
		requireAuthority(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE,
				"Only organization Administrators and Standard members can manage invoice reminder settings.");
	}

	public void checkLineItemsRead() {
		requireAuthority(OrganizationPrivilege.ORG_LINE_ITEMS_READ,
				"Insufficient privileges to view organization predefined line items.");
	}

	public void checkLineItemsManage() {
		requireAuthority(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE,
				"Only organization Administrators and Standard members can manage predefined line items.");
	}

	public boolean hasAuthority(String requiredAuthority) {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated()) {
			return false;
		}
		Collection<? extends GrantedAuthority> reachable = getReachableAuthorities(auth);
		return reachable.stream().anyMatch(ga -> requiredAuthority.equals(ga.getAuthority()));
	}

	private void requireAuthority(String requiredAuthority, String message) {
		if (!hasAuthority(requiredAuthority)) {
			throw new AccessDeniedException(message);
		}
	}

	private Collection<? extends GrantedAuthority> getReachableAuthorities(Authentication auth) {
		RoleHierarchy hierarchy = roleHierarchyProvider != null ? roleHierarchyProvider.getIfAvailable() : null;
		if (hierarchy != null) {
			return hierarchy.getReachableGrantedAuthorities(auth.getAuthorities());
		}
		return auth.getAuthorities();
	}
}
