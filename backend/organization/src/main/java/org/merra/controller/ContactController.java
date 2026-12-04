package org.merra.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.bind.annotation.RequestBody;
import jakarta.validation.Valid;

import java.util.List;

import org.merra.api.ApiResponse;
import org.merra.dto.ContactAccountNumberExistsResponse;
import org.merra.dto.ContactDetailResponse;
import org.merra.dto.ContactResponse;
import org.merra.dto.ContactsByOrganizationResponse;
import org.merra.dto.NewContactrequest;
import org.merra.dto.UpdateContactRequest;
import org.merra.services.ContactService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Exposes REST endpoints for managing and retrieving business contacts data.
 */
@RestController
@RequestMapping("api/business/contact/")
public class ContactController {
	private final ContactService contactService;

	/**
	 * Creates a controller instance with the contact service dependency.
	 *
	 * @param contactService The service that provides contact retrieval operations.
	 */
	public ContactController(ContactService contactService) {
		this.contactService = contactService;
	}

	/**
	 * Retrieves all contacts associated with the current organization.
	 * Handles HTTP GET requests for the contact collection resource.
	 *
	 * @return A {@link ResponseEntity} containing an {@link ApiResponse} whose data
	 *         payload is a list of {@link ContactsByOrganizationResponse} items.
	 */
	@PreAuthorize("hasAuthority('CONTACT_READ')")
	@GetMapping("all")
	public ResponseEntity<ApiResponse<List<ContactsByOrganizationResponse>>> contactByOrganization() {
		List<ContactsByOrganizationResponse> contacts = contactService.getContactsByOrganizationId();
		ApiResponse<List<ContactsByOrganizationResponse>> response = new ApiResponse<>();
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(contacts);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@PostMapping("new")
	public ResponseEntity<ApiResponse<ContactResponse>> newContact(@RequestBody @Valid NewContactrequest request) {
		var res = contactService.newSimpleContact(request);
		ApiResponse<ContactResponse> response = new ApiResponse<>();
		response.setMessage("new contact created successfully");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(res);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAuthority('CONTACT_READ')")
	@GetMapping("check-account-number")
	public ResponseEntity<ApiResponse<ContactAccountNumberExistsResponse>> checkAccountNumber(
			@RequestParam("accountNumber") String accountNumber) {
		boolean exists = contactService.checkIfAccountNumberExists(accountNumber);
		ApiResponse<ContactAccountNumberExistsResponse> response = new ApiResponse<>();
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(new ContactAccountNumberExistsResponse(accountNumber, exists));
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAuthority('CONTACT_READ')")
	@GetMapping("{id}")
	public ResponseEntity<ApiResponse<ContactDetailResponse>> getContactById(@PathVariable("id") java.util.UUID contactId) {
		ContactDetailResponse detail = contactService.getContactById(contactId);
		ApiResponse<ContactDetailResponse> response = new ApiResponse<>();
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(detail);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@PutMapping("{id}")
	public ResponseEntity<ApiResponse<ContactDetailResponse>> updateContact(
			@PathVariable("id") java.util.UUID contactId,
			@RequestBody @Valid UpdateContactRequest request) {
		ContactDetailResponse detail = contactService.updateContact(contactId, request);
		ApiResponse<ContactDetailResponse> response = new ApiResponse<>();
		response.setMessage("Contact updated successfully");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(detail);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@DeleteMapping("{id}")
	public ResponseEntity<ApiResponse<Void>> deleteContact(@PathVariable("id") java.util.UUID contactId) {
		contactService.deleteContact(contactId);
		ApiResponse<Void> response = new ApiResponse<>();
		response.setMessage("Contact deleted successfully");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		return ResponseEntity.ok(response);
	}

}
