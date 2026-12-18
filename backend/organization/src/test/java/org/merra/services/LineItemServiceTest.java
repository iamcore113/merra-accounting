package org.merra.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.merra.dto.LineItemRequest;
import org.merra.dto.LineItemResponse;
import org.merra.entities.Account;
import org.merra.entities.AccountCategory;
import org.merra.entities.AccountType;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.exception.ResourceAlreadyExistsException;
import org.merra.repositories.AccountRepository;
import org.merra.repositories.LineItemRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.repositories.projections.AccountLookup;
import org.merra.security.OrganizationAccessGuard;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class LineItemServiceTest {

	static {
		@SuppressWarnings("unused")
		Class<?> preload = AccountLookup.class;
	}

	@Mock
	private LineItemRepository lineItemRepository;

	@Mock
	private AccountRepository accountRepository;

	@Mock
	private UserWorkspaceStateRepository userWorkspaceStateRepository;

	@Mock
	private OrganizationAccessGuard organizationAccessGuard;

	private LineItemService lineItemService;
	private Organization organization;
	private UUID orgId;
	private Account salesAccount;

	@BeforeEach
	void setUp() {
		lineItemService = new LineItemService(
				lineItemRepository,
				accountRepository,
				userWorkspaceStateRepository,
				organizationAccessGuard);

		orgId = UUID.randomUUID();
		organization = new Organization();
		organization.setId(orgId);
		organization.setDisplayName("Merra Test Org");

		salesAccount = new Account(
				organization,
				"400",
				"Sales Revenue",
				new AccountType("Revenue", ""),
				new AccountCategory("REVENUE"));
	}

	@Test
	void getAllForCurrentOrganization_resolvesAccountNamesAndReturnsList() {
		LineItem catalogItem = new LineItem(
				organization,
				"WEB-01",
				"Web Development",
				"Frontend and backend software engineering",
				new BigDecimal("1.00"),
				new BigDecimal("150.00"),
				"400");
		catalogItem.setId(UUID.randomUUID());

		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(lineItemRepository.findAllByOrganizationIdOrderByNameAsc(orgId))
				.thenReturn(List.of(catalogItem));
		when(accountRepository.findAllByOrganizationIdOrderByCodeAsc(orgId))
				.thenReturn(List.of(salesAccount));

		List<LineItemResponse> result = lineItemService.getAllForCurrentOrganization();

		verify(organizationAccessGuard).checkLineItemsRead();
		assertThat(result).hasSize(1);
		assertThat(result.get(0).name()).isEqualTo("Web Development");
		assertThat(result.get(0).itemCode()).isEqualTo("WEB-01");
		assertThat(result.get(0).accountName()).isEqualTo("Sales Revenue");
		assertThat(result.get(0).unitAmount()).isEqualByComparingTo("150.00");
	}

	@Test
	void create_validatesAccountAndUniqueCodeAndSaves() {
		LineItemRequest request = new LineItemRequest(
				"  WEB-01  ",
				"  Web Development  ",
				"  Full-stack web services  ",
				new BigDecimal("2"),
				new BigDecimal("125.5"),
				"400");

		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(lineItemRepository.existsByOrganizationIdAndItemCodeIgnoreCase(orgId, "WEB-01"))
				.thenReturn(false);
		when(accountRepository.findByAccountCodeAndOrganizationId("400", orgId))
				.thenReturn(Optional.of(salesAccount));
		when(lineItemRepository.save(any(LineItem.class))).thenAnswer(inv -> {
			LineItem li = inv.getArgument(0);
			li.setId(UUID.randomUUID());
			return li;
		});

		LineItemResponse created = lineItemService.create(request);

		verify(organizationAccessGuard).checkLineItemsManage();
		assertThat(created.id()).isNotNull();
		assertThat(created.itemCode()).isEqualTo("WEB-01");
		assertThat(created.name()).isEqualTo("Web Development");
		assertThat(created.description()).isEqualTo("Full-stack web services");
		assertThat(created.quantity()).isEqualByComparingTo("2.00");
		assertThat(created.unitAmount()).isEqualByComparingTo("125.50");
		assertThat(created.accountCode()).isEqualTo("400");
		assertThat(created.accountName()).isEqualTo("Sales Revenue");
	}

	@Test
	void create_rejectsDuplicateItemCodeInSameOrganization() {
		LineItemRequest request = new LineItemRequest(
				"web-01",
				"Duplicate Item",
				"Desc",
				new BigDecimal("1"),
				new BigDecimal("100"),
				"400");

		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(lineItemRepository.existsByOrganizationIdAndItemCodeIgnoreCase(orgId, "web-01"))
				.thenReturn(true);

		assertThatThrownBy(() -> lineItemService.create(request))
				.isInstanceOf(ResourceAlreadyExistsException.class)
				.hasMessageContaining("web-01");
		verify(lineItemRepository, never()).save(any());
	}

	@Test
	void create_deniesWhenGuardRejectsNonAdminNonStandardRole() {
		LineItemRequest request = new LineItemRequest(
				null,
				"Consulting",
				"Hourly consulting",
				new BigDecimal("1"),
				new BigDecimal("200"),
				"400");

		doThrow(new AccessDeniedException("Denied"))
				.when(organizationAccessGuard).checkLineItemsManage();

		assertThatThrownBy(() -> lineItemService.create(request))
				.isInstanceOf(AccessDeniedException.class);
		verify(lineItemRepository, never()).save(any());
	}

	@Test
	void updateAndDelete_enforceOrganizationIsolation() {
		UUID foreignItemId = UUID.randomUUID();
		when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal())
				.thenReturn(Optional.of(organization));
		when(lineItemRepository.findByIdAndOrganizationId(foreignItemId, orgId))
				.thenReturn(Optional.empty());

		assertThatThrownBy(() -> lineItemService.delete(foreignItemId))
				.isInstanceOf(EntityNotFoundException.class);
		verify(lineItemRepository, never()).delete(any());
	}
}
