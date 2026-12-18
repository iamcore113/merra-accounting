package org.merra.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.merra.enums.OrganizationRole;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class OrganizationAccessGuardTest {

	private final OrganizationAccessGuard guard;

	OrganizationAccessGuardTest() {
		RoleHierarchy hierarchy = RoleHierarchyImpl.withRolePrefix("")
				.role(OrganizationRole.ADMINISTRATOR.toAuthority()).implies(
						OrganizationRole.STANDARD.toAuthority(),
						OrganizationPrivilege.ORG_SETTINGS_WRITE,
						OrganizationPrivilege.ORG_MEMBERS_MANAGE,
						OrganizationPrivilege.ORG_INVITATIONS_MANAGE,
						OrganizationPrivilege.ORG_NETWORK_KEY_MANAGE)
				.role(OrganizationRole.STANDARD.toAuthority()).implies(
						OrganizationRole.SALES_AND_PURCHASES.toAuthority(),
						OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ,
						OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE,
						OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE,
						OrganizationPrivilege.ACCOUNT_WRITE,
						OrganizationPrivilege.CONTACT_WRITE,
						OrganizationPrivilege.JOURNAL_WRITE)
				.role(OrganizationRole.SALES_AND_PURCHASES.toAuthority()).implies(
						OrganizationRole.SALES.toAuthority(),
						OrganizationRole.PURCHASES.toAuthority(),
						OrganizationRole.DRAFT_SALES_AND_PURCHASES.toAuthority())
				.role(OrganizationRole.SALES.toAuthority()).implies(
						OrganizationRole.VIEWER.toAuthority(),
						OrganizationPrivilege.SALES_DRAFT,
						OrganizationPrivilege.SALES_APPROVE,
						OrganizationPrivilege.SALES_VOID,
						OrganizationPrivilege.SALES_DELETE,
						OrganizationPrivilege.CONTACT_CUSTOMER_WRITE)
				.role(OrganizationRole.PURCHASES.toAuthority()).implies(
						OrganizationRole.VIEWER.toAuthority(),
						OrganizationPrivilege.PURCHASES_DRAFT,
						OrganizationPrivilege.PURCHASES_APPROVE,
						OrganizationPrivilege.PURCHASES_VOID,
						OrganizationPrivilege.PURCHASES_DELETE,
						OrganizationPrivilege.CONTACT_SUPPLIER_WRITE)
				.role(OrganizationRole.DRAFT_SALES_AND_PURCHASES.toAuthority()).implies(
						OrganizationRole.VIEWER.toAuthority(),
						OrganizationPrivilege.SALES_DRAFT,
						OrganizationPrivilege.PURCHASES_DRAFT)
				.role(OrganizationRole.VIEWER.toAuthority()).implies(
						OrganizationPrivilege.ROLE_IDLE,
						OrganizationPrivilege.ORG_READ,
						OrganizationPrivilege.ORG_LINE_ITEMS_READ,
						OrganizationPrivilege.ACCOUNT_READ,
						OrganizationPrivilege.CONTACT_READ,
						OrganizationPrivilege.SALES_READ,
						OrganizationPrivilege.PURCHASES_READ,
						OrganizationPrivilege.JOURNAL_READ,
						OrganizationPrivilege.TAX_READ)
				.build();

		StaticListableBeanFactory bf = new StaticListableBeanFactory();
		bf.addBean("roleHierarchy", hierarchy);
		this.guard = new OrganizationAccessGuard(bf.getBeanProvider(RoleHierarchy.class));
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	private void authenticateAs(OrganizationRole role) {
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(
						"user@merra.example",
						null,
						List.of(new SimpleGrantedAuthority(role.toAuthority()))));
	}

	@Test
	void draftRoleCanCreateDraftsButCannotApproveOrManageContacts() {
		authenticateAs(OrganizationRole.DRAFT_SALES_AND_PURCHASES);

		assertDoesNotThrow(() -> guard.checkInvoiceWrite(false, "DRAFT"));
		assertDoesNotThrow(() -> guard.checkInvoiceWrite(true, "DRAFT"));

		assertThrows(AccessDeniedException.class, () -> guard.checkInvoiceWrite(false, "AUTHORISED"));
		assertThrows(AccessDeniedException.class, () -> guard.checkInvoiceWrite(true, "SUBMITTED"));
		assertThrows(AccessDeniedException.class, () -> guard.checkInvoiceDelete(false));
		assertThrows(AccessDeniedException.class, () -> guard.checkContactWrite(true, false));
	}

	@Test
	void salesRoleHandlesCustomerInvoicesAndCustomerContactsOnly() {
		authenticateAs(OrganizationRole.SALES);

		assertDoesNotThrow(() -> guard.checkInvoiceWrite(false, "AUTHORISED"));
		assertDoesNotThrow(() -> guard.checkInvoiceDelete(false));
		assertDoesNotThrow(() -> guard.checkContactWrite(true, false));

		assertThrows(AccessDeniedException.class, () -> guard.checkInvoiceWrite(true, "DRAFT"));
		assertThrows(AccessDeniedException.class, () -> guard.checkContactWrite(false, true));
		assertThrows(AccessDeniedException.class, () -> guard.checkContactWrite(true, true));
	}

	@Test
	void purchasesRoleHandlesSupplierBillsAndSupplierContactsOnly() {
		authenticateAs(OrganizationRole.PURCHASES);

		assertDoesNotThrow(() -> guard.checkInvoiceWrite(true, "AUTHORISED"));
		assertDoesNotThrow(() -> guard.checkInvoiceDelete(true));
		assertDoesNotThrow(() -> guard.checkContactWrite(false, true));

		assertThrows(AccessDeniedException.class, () -> guard.checkInvoiceWrite(false, "DRAFT"));
		assertThrows(AccessDeniedException.class, () -> guard.checkContactWrite(true, false));
		assertThrows(AccessDeniedException.class, () -> guard.checkContactWrite(true, true));
	}

	@Test
	void salesAndPurchasesAndStandardCanManageBothDirectionsAndDualContacts() {
		authenticateAs(OrganizationRole.SALES_AND_PURCHASES);
		assertDoesNotThrow(() -> guard.checkInvoiceWrite(false, "AUTHORISED"));
		assertDoesNotThrow(() -> guard.checkInvoiceWrite(true, "AUTHORISED"));
		assertDoesNotThrow(() -> guard.checkContactWrite(true, true));

		authenticateAs(OrganizationRole.VIEWER);
		assertThrows(AccessDeniedException.class, () -> guard.checkInvoiceWrite(false, "DRAFT"));
		assertThrows(AccessDeniedException.class, () -> guard.checkContactWrite(true, false));
	}

	@Test
	void onlyAdministratorAndStandardCanReadOrManageInvoiceReminders() {
		authenticateAs(OrganizationRole.ADMINISTRATOR);
		assertDoesNotThrow(guard::checkInvoiceRemindersRead);
		assertDoesNotThrow(guard::checkInvoiceRemindersManage);

		authenticateAs(OrganizationRole.STANDARD);
		assertDoesNotThrow(guard::checkInvoiceRemindersRead);
		assertDoesNotThrow(guard::checkInvoiceRemindersManage);

		for (OrganizationRole forbiddenRole : List.of(
				OrganizationRole.SALES_AND_PURCHASES,
				OrganizationRole.SALES,
				OrganizationRole.PURCHASES,
				OrganizationRole.DRAFT_SALES_AND_PURCHASES,
				OrganizationRole.VIEWER)) {
			authenticateAs(forbiddenRole);
			assertThrows(AccessDeniedException.class, guard::checkInvoiceRemindersRead,
					"Expected read denial for " + forbiddenRole);
			assertThrows(AccessDeniedException.class, guard::checkInvoiceRemindersManage,
					"Expected manage denial for " + forbiddenRole);
		}
	}

	@Test
	void onlyAdministratorAndStandardCanManageLineItemsWhileAllOrgMembersCanRead() {
		authenticateAs(OrganizationRole.ADMINISTRATOR);
		assertDoesNotThrow(guard::checkLineItemsRead);
		assertDoesNotThrow(guard::checkLineItemsManage);

		authenticateAs(OrganizationRole.STANDARD);
		assertDoesNotThrow(guard::checkLineItemsRead);
		assertDoesNotThrow(guard::checkLineItemsManage);

		for (OrganizationRole readOnlyCatalogRole : List.of(
				OrganizationRole.SALES_AND_PURCHASES,
				OrganizationRole.SALES,
				OrganizationRole.PURCHASES,
				OrganizationRole.DRAFT_SALES_AND_PURCHASES,
				OrganizationRole.VIEWER)) {
			authenticateAs(readOnlyCatalogRole);
			assertDoesNotThrow(guard::checkLineItemsRead,
					"Expected read allowed for " + readOnlyCatalogRole);
			assertThrows(AccessDeniedException.class, guard::checkLineItemsManage,
					"Expected manage denial for " + readOnlyCatalogRole);
		}
	}
}
