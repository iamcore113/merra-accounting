package org.merra.services;

import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.merra.dto.LineItemRequest;
import org.merra.dto.LineItemResponse;
import org.merra.entities.Account;
import org.merra.entities.LineItem;
import org.merra.entities.Organization;
import org.merra.exception.ResourceAlreadyExistsException;
import org.merra.exceptions.OrganizationExceptions;
import org.merra.repositories.AccountRepository;
import org.merra.repositories.LineItemRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.OrganizationAccessGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Manages organization-scoped predefined line items stored in {@code app.line_item}.
 */
@Service
@Validated
public class LineItemService {

	private final LineItemRepository lineItemRepository;
	private final AccountRepository accountRepository;
	private final UserWorkspaceStateRepository userWorkspaceStateRepository;
	private final OrganizationAccessGuard organizationAccessGuard;

	public LineItemService(
			LineItemRepository lineItemRepository,
			AccountRepository accountRepository,
			UserWorkspaceStateRepository userWorkspaceStateRepository) {
		this(lineItemRepository, accountRepository, userWorkspaceStateRepository, null);
	}

	@Autowired
	public LineItemService(
			LineItemRepository lineItemRepository,
			AccountRepository accountRepository,
			UserWorkspaceStateRepository userWorkspaceStateRepository,
			@Autowired(required = false) OrganizationAccessGuard organizationAccessGuard) {
		this.lineItemRepository = lineItemRepository;
		this.accountRepository = accountRepository;
		this.userWorkspaceStateRepository = userWorkspaceStateRepository;
		this.organizationAccessGuard = organizationAccessGuard;
	}

	@Transactional(readOnly = true)
	public List<LineItemResponse> getAllForCurrentOrganization() {
		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkLineItemsRead();
		}
		Organization currentOrg = getCurrentOrganization();
		List<LineItem> items = lineItemRepository.findAllByOrganizationIdOrderByNameAsc(currentOrg.getId());
		if (items.isEmpty()) {
			return List.of();
		}

		Map<String, String> accountNamesByCode = new HashMap<>();
		for (Account acc : accountRepository.findAllByOrganizationIdOrderByCodeAsc(currentOrg.getId())) {
			if (acc.getCode() != null) {
				accountNamesByCode.put(acc.getCode(), acc.getAccountName());
			}
		}

		return items.stream()
				.map(item -> toResponse(item, accountNamesByCode.get(item.getAccountCode())))
				.toList();
	}

	@Transactional
	public LineItemResponse create(@Valid @NotNull LineItemRequest request) {
		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkLineItemsManage();
		}
		Organization currentOrg = getCurrentOrganization();
		String normalizedCode = normalizeItemCode(request.itemCode());

		if (normalizedCode != null
				&& lineItemRepository.existsByOrganizationIdAndItemCodeIgnoreCase(currentOrg.getId(), normalizedCode)) {
			throw new ResourceAlreadyExistsException(
					"A predefined line item with code '" + normalizedCode + "' already exists in this organization.");
		}

		String accountCode = request.accountCode().trim();
		Account account = accountRepository.findByAccountCodeAndOrganizationId(accountCode, currentOrg.getId())
				.orElseThrow(() -> new EntityNotFoundException(
						"Account code '" + accountCode + "' was not found in this organization's chart of accounts."));

		LineItem lineItem = new LineItem(
				currentOrg,
				normalizedCode,
				request.name().trim(),
				request.description().trim(),
				request.quantity().setScale(2, RoundingMode.HALF_UP),
				request.unitAmount().setScale(2, RoundingMode.HALF_UP),
				account.getCode());

		LineItem saved = lineItemRepository.save(lineItem);
		return toResponse(saved, account.getAccountName());
	}

	@Transactional
	public LineItemResponse update(@NotNull UUID id, @Valid @NotNull LineItemRequest request) {
		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkLineItemsManage();
		}
		Organization currentOrg = getCurrentOrganization();
		LineItem existing = lineItemRepository.findByIdAndOrganizationId(id, currentOrg.getId())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_LINE_ITEM));

		String normalizedCode = normalizeItemCode(request.itemCode());
		if (normalizedCode != null
				&& lineItemRepository.existsByOrganizationIdAndItemCodeIgnoreCaseAndIdNot(
						currentOrg.getId(), normalizedCode, existing.getId())) {
			throw new ResourceAlreadyExistsException(
					"A predefined line item with code '" + normalizedCode + "' already exists in this organization.");
		}

		String accountCode = request.accountCode().trim();
		Account account = accountRepository.findByAccountCodeAndOrganizationId(accountCode, currentOrg.getId())
				.orElseThrow(() -> new EntityNotFoundException(
						"Account code '" + accountCode + "' was not found in this organization's chart of accounts."));

		existing.setItemCode(normalizedCode);
		existing.setName(request.name().trim());
		existing.setDescription(request.description().trim());
		existing.setQuantity(request.quantity().setScale(2, RoundingMode.HALF_UP));
		existing.setUnitAmount(request.unitAmount().setScale(2, RoundingMode.HALF_UP));
		existing.setAccountCode(account.getCode());

		LineItem saved = lineItemRepository.save(existing);
		return toResponse(saved, account.getAccountName());
	}

	@Transactional
	public void delete(@NotNull UUID id) {
		if (organizationAccessGuard != null) {
			organizationAccessGuard.checkLineItemsManage();
		}
		Organization currentOrg = getCurrentOrganization();
		LineItem existing = lineItemRepository.findByIdAndOrganizationId(id, currentOrg.getId())
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_LINE_ITEM));
		lineItemRepository.delete(existing);
	}

	private String normalizeItemCode(String rawCode) {
		if (rawCode == null || rawCode.isBlank()) {
			return null;
		}
		return rawCode.trim();
	}

	private Organization getCurrentOrganization() {
		return userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
				.orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));
	}

	private LineItemResponse toResponse(LineItem item, String accountName) {
		return new LineItemResponse(
				item.getId(),
				item.getItemCode(),
				item.getName(),
				item.getDescription(),
				item.getQuantity(),
				item.getUnitAmount(),
				item.getAccountCode(),
				accountName,
				item.getCreatedAt(),
				item.getUpdatedAt());
	}
}
