package org.merra.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.merra.entities.UserAccount;
import org.merra.enums.OrganizationRole;
import org.merra.security.OrganizationPrivilege;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class RoleHierarchyAndPrivilegeTest {

	private final RoleHierarchy hierarchy = SecurityConfig.roleHierarchy();

	private Set<String> reachable(String authority) {
		return hierarchy.getReachableGrantedAuthorities(Set.of(new SimpleGrantedAuthority(authority)))
				.stream()
				.map(GrantedAuthority::getAuthority)
				.collect(Collectors.toSet());
	}

	@Test
	void administratorReachesAllRolesAndPrivileges() {
		Set<String> auths = reachable(OrganizationRole.ADMINISTRATOR.toAuthority());
		for (OrganizationRole role : OrganizationRole.values()) {
			assertTrue(auths.contains(role.toAuthority()), "Expected reachability of " + role.toAuthority());
		}
		assertTrue(auths.contains(OrganizationPrivilege.ROLE_IDLE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_SETTINGS_WRITE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_MEMBERS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_INVITATIONS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_NETWORK_KEY_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_READ));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ACCOUNT_WRITE));
		assertTrue(auths.contains(OrganizationPrivilege.SALES_APPROVE));
		assertTrue(auths.contains(OrganizationPrivilege.PURCHASES_APPROVE));
	}

	@Test
	void standardReachesEverydayAccountingButNotOrgAdmin() {
		Set<String> auths = reachable(OrganizationRole.STANDARD.toAuthority());
		assertTrue(auths.contains(OrganizationRole.SALES_AND_PURCHASES.toAuthority()));
		assertTrue(auths.contains(OrganizationPrivilege.ACCOUNT_WRITE));
		assertTrue(auths.contains(OrganizationPrivilege.CONTACT_WRITE));
		assertTrue(auths.contains(OrganizationPrivilege.JOURNAL_WRITE));
		assertTrue(auths.contains(OrganizationPrivilege.SALES_APPROVE));
		assertTrue(auths.contains(OrganizationPrivilege.PURCHASES_APPROVE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_READ));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE));

		assertFalse(auths.contains(OrganizationPrivilege.ORG_SETTINGS_WRITE));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_MEMBERS_MANAGE));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_INVITATIONS_MANAGE));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_NETWORK_KEY_MANAGE));
	}

	@Test
	void salesAndPurchasesAreIsolatedSiblingBranches() {
		Set<String> sales = reachable(OrganizationRole.SALES.toAuthority());
		assertTrue(sales.contains(OrganizationRole.VIEWER.toAuthority()));
		assertTrue(sales.contains(OrganizationPrivilege.SALES_DRAFT));
		assertTrue(sales.contains(OrganizationPrivilege.SALES_APPROVE));
		assertTrue(sales.contains(OrganizationPrivilege.CONTACT_CUSTOMER_WRITE));
		assertFalse(sales.contains(OrganizationPrivilege.PURCHASES_DRAFT));
		assertFalse(sales.contains(OrganizationPrivilege.PURCHASES_APPROVE));
		assertFalse(sales.contains(OrganizationPrivilege.CONTACT_SUPPLIER_WRITE));
		assertFalse(sales.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ));
		assertFalse(sales.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE));
		assertTrue(sales.contains(OrganizationPrivilege.ORG_LINE_ITEMS_READ));
		assertFalse(sales.contains(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE));

		Set<String> purchases = reachable(OrganizationRole.PURCHASES.toAuthority());
		assertTrue(purchases.contains(OrganizationRole.VIEWER.toAuthority()));
		assertTrue(purchases.contains(OrganizationPrivilege.PURCHASES_DRAFT));
		assertTrue(purchases.contains(OrganizationPrivilege.PURCHASES_APPROVE));
		assertTrue(purchases.contains(OrganizationPrivilege.CONTACT_SUPPLIER_WRITE));
		assertFalse(purchases.contains(OrganizationPrivilege.SALES_DRAFT));
		assertFalse(purchases.contains(OrganizationPrivilege.SALES_APPROVE));
		assertFalse(purchases.contains(OrganizationPrivilege.CONTACT_CUSTOMER_WRITE));
		assertFalse(purchases.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ));
		assertFalse(purchases.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE));
		assertTrue(purchases.contains(OrganizationPrivilege.ORG_LINE_ITEMS_READ));
		assertFalse(purchases.contains(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE));
	}

	@Test
	void salesAndPurchasesRoleImpliesBothBranchesAndDraft() {
		Set<String> auths = reachable(OrganizationRole.SALES_AND_PURCHASES.toAuthority());
		assertTrue(auths.contains(OrganizationRole.SALES.toAuthority()));
		assertTrue(auths.contains(OrganizationRole.PURCHASES.toAuthority()));
		assertTrue(auths.contains(OrganizationRole.DRAFT_SALES_AND_PURCHASES.toAuthority()));
		assertTrue(auths.contains(OrganizationPrivilege.SALES_APPROVE));
		assertTrue(auths.contains(OrganizationPrivilege.PURCHASES_APPROVE));
		assertFalse(auths.contains(OrganizationPrivilege.ACCOUNT_WRITE));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_READ));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE));
	}

	@Test
	void draftSalesAndPurchasesCannotApproveOrWriteContacts() {
		Set<String> auths = reachable(OrganizationRole.DRAFT_SALES_AND_PURCHASES.toAuthority());
		assertTrue(auths.contains(OrganizationRole.VIEWER.toAuthority()));
		assertTrue(auths.contains(OrganizationPrivilege.SALES_DRAFT));
		assertTrue(auths.contains(OrganizationPrivilege.PURCHASES_DRAFT));
		assertFalse(auths.contains(OrganizationPrivilege.SALES_APPROVE));
		assertFalse(auths.contains(OrganizationPrivilege.PURCHASES_APPROVE));
		assertFalse(auths.contains(OrganizationPrivilege.CONTACT_CUSTOMER_WRITE));
		assertFalse(auths.contains(OrganizationPrivilege.CONTACT_SUPPLIER_WRITE));
	}

	@Test
	void viewerCanReadOnlyAndImpliesIdle() {
		Set<String> auths = reachable(OrganizationRole.VIEWER.toAuthority());
		assertTrue(auths.contains(OrganizationPrivilege.ROLE_IDLE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_READ));
		assertTrue(auths.contains(OrganizationPrivilege.SALES_READ));
		assertTrue(auths.contains(OrganizationPrivilege.PURCHASES_READ));
		assertFalse(auths.contains(OrganizationPrivilege.SALES_DRAFT));
		assertFalse(auths.contains(OrganizationPrivilege.PURCHASES_DRAFT));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_READ));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_INVOICE_REMINDERS_MANAGE));
		assertTrue(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_READ));
		assertFalse(auths.contains(OrganizationPrivilege.ORG_LINE_ITEMS_MANAGE));
	}

	@Test
	void idleAndUserAccountRolesDoNotReachOrgRead() {
		Set<String> idle = reachable(OrganizationPrivilege.ROLE_IDLE);
		assertEquals(Set.of(OrganizationPrivilege.ROLE_IDLE), idle);

		Set<String> user = reachable(OrganizationPrivilege.ROLE_USER);
		assertTrue(user.contains(OrganizationPrivilege.ROLE_IDLE));
		assertFalse(user.contains(OrganizationRole.VIEWER.toAuthority()));
		assertFalse(user.contains(OrganizationPrivilege.ORG_READ));
	}

	@Test
	void userAccountNormalizesRolePrefixCorrectly() {
		UserAccount account = new UserAccount("test@merra.example", "secret");
		assertEquals("ROLE_IDLE", account.getRoles());
		assertEquals("ROLE_IDLE", account.getAuthorities().iterator().next().getAuthority());

		account.setRoles("user");
		assertEquals("ROLE_USER", account.getRoles());

		account.setRoles("ROLE_IDLE");
		assertEquals("ROLE_IDLE", account.getRoles());

		assertEquals(OrganizationRole.ADMINISTRATOR, OrganizationRole.fromString("ROLE_CREATOR"));
		assertEquals(OrganizationRole.SALES, OrganizationRole.fromString("INVOICE_ONLY"));
		assertThrows(IllegalArgumentException.class, () -> OrganizationRole.fromString("UNKNOWN_ROLE"));
	}
}
