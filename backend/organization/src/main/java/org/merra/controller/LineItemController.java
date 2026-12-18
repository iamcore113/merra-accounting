package org.merra.controller;

import java.util.List;
import java.util.UUID;

import org.merra.api.ApiResponse;
import org.merra.dto.LineItemRequest;
import org.merra.dto.LineItemResponse;
import org.merra.services.LineItemService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;

/**
 * REST endpoints for organization predefined line items.
 * Read access is available to all organization members for invoice creation;
 * create, update, and delete operations are restricted to {@code ADMINISTRATOR} and {@code STANDARD} members.
 */
@RestController
@RequestMapping("api/business/invoice/line-items")
public class LineItemController {

	private final LineItemService lineItemService;

	public LineItemController(LineItemService lineItemService) {
		this.lineItemService = lineItemService;
	}

	@PreAuthorize("hasAuthority('ORG_LINE_ITEMS_READ')")
	@Operation(summary = "List predefined line items for the current organization")
	@GetMapping
	public ResponseEntity<ApiResponse<List<LineItemResponse>>> getAllLineItems() {
		return ResponseEntity.ok(new ApiResponse<>(
				"Predefined line items retrieved successfully.",
				true,
				HttpStatus.OK,
				lineItemService.getAllForCurrentOrganization()));
	}

	@PreAuthorize("hasAuthority('ORG_LINE_ITEMS_MANAGE')")
	@Operation(summary = "Create a predefined line item for the current organization")
	@PostMapping
	public ResponseEntity<ApiResponse<LineItemResponse>> createLineItem(
			@Valid @RequestBody LineItemRequest request) {
		LineItemResponse created = lineItemService.create(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(
				"Predefined line item created successfully.",
				true,
				HttpStatus.CREATED,
				created));
	}

	@PreAuthorize("hasAuthority('ORG_LINE_ITEMS_MANAGE')")
	@Operation(summary = "Update an existing predefined line item for the current organization")
	@PutMapping("/{id}")
	public ResponseEntity<ApiResponse<LineItemResponse>> updateLineItem(
			@PathVariable("id") UUID id,
			@Valid @RequestBody LineItemRequest request) {
		LineItemResponse updated = lineItemService.update(id, request);
		return ResponseEntity.ok(new ApiResponse<>(
				"Predefined line item updated successfully.",
				true,
				HttpStatus.OK,
				updated));
	}

	@PreAuthorize("hasAuthority('ORG_LINE_ITEMS_MANAGE')")
	@Operation(summary = "Delete a predefined line item from the current organization")
	@DeleteMapping("/{id}")
	public ResponseEntity<ApiResponse<Void>> deleteLineItem(@PathVariable("id") UUID id) {
		lineItemService.delete(id);
		ApiResponse<Void> response = new ApiResponse<>();
		response.setMessage("Predefined line item deleted successfully.");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		return ResponseEntity.ok(response);
	}
}
