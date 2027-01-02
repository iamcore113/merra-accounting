package org.merra.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.bind.annotation.RequestBody;
import jakarta.validation.Valid;

import java.util.List;

import org.merra.api.ApiResponse;
import org.merra.dto.ContactAccountNumberExistsResponse;
import org.merra.dto.ContactDeleteCheckResponse;
import org.merra.dto.ContactDetailResponse;
import org.merra.dto.ContactImportCommitRequest;
import org.merra.dto.ContactImportCommitResponse;
import org.merra.dto.ContactImportParseResponse;
import org.merra.dto.ContactImportPreviewRequest;
import org.merra.dto.ContactImportPreviewResponse;
import org.merra.dto.ContactResponse;
import org.merra.dto.ContactsByOrganizationResponse;
import org.merra.dto.ContactsPageResponse;
import org.merra.dto.NewContactrequest;
import org.merra.dto.UpdateContactRequest;
import org.merra.services.ContactImportService;
import org.merra.services.ContactService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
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
	private final ContactImportService contactImportService;

	/**
	 * Creates a controller instance with the contact service dependencies.
	 *
	 * @param contactService       The service that provides contact retrieval operations.
	 * @param contactImportService The service that provides bulk spreadsheet import operations.
	 */
	public ContactController(ContactService contactService, ContactImportService contactImportService) {
		this.contactService = contactService;
		this.contactImportService = contactImportService;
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

	@PreAuthorize("hasAuthority('CONTACT_READ')")
	@GetMapping("paged")
	public ResponseEntity<ApiResponse<ContactsPageResponse>> contactsPaged(
			@RequestParam(value = "page", defaultValue = "0") int page,
			@RequestParam(value = "size", defaultValue = "10") int size,
			@RequestParam(value = "search", required = false) String search) {
		ContactsPageResponse paged = contactService.getContactsPage(page, size, search);
		ApiResponse<ContactsPageResponse> response = new ApiResponse<>();
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(paged);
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
	@GetMapping("{id}/delete-check")
	public ResponseEntity<ApiResponse<ContactDeleteCheckResponse>> checkContactDeletion(
			@PathVariable("id") java.util.UUID contactId) {
		ContactDeleteCheckResponse check = contactService.checkContactDeletion(contactId);
		ApiResponse<ContactDeleteCheckResponse> response = new ApiResponse<>();
		response.setMessage("Contact deletion check completed");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(check);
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

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@PostMapping(value = "import/parse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<ApiResponse<ContactImportParseResponse>> parseContactImport(
			@RequestParam("file") MultipartFile file,
			@RequestParam(value = "sheetName", required = false) String sheetName,
			@RequestParam(value = "headerRowIndex", required = false, defaultValue = "1") Integer headerRowIndex) {
		ContactImportParseResponse parsed = contactImportService.parseFile(file, sheetName, headerRowIndex);
		ApiResponse<ContactImportParseResponse> response = new ApiResponse<>();
		response.setMessage("File parsed successfully");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(parsed);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@PostMapping("import/preview")
	public ResponseEntity<ApiResponse<ContactImportPreviewResponse>> previewContactImport(
			@RequestBody @Valid ContactImportPreviewRequest request) {
		ContactImportPreviewResponse preview = contactImportService.preview(request);
		ApiResponse<ContactImportPreviewResponse> response = new ApiResponse<>();
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(preview);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@PostMapping("import/commit")
	public ResponseEntity<ApiResponse<ContactImportCommitResponse>> commitContactImport(
			@RequestBody @Valid ContactImportCommitRequest request) {
		ContactImportCommitResponse result = contactImportService.commit(request);
		ApiResponse<ContactImportCommitResponse> response = new ApiResponse<>();
		response.setMessage("Contact import completed");
		response.setSuccess(true);
		response.setResponse(HttpStatus.OK);
		response.setData(result);
		return ResponseEntity.ok(response);
	}

	@PreAuthorize("hasAnyAuthority('CONTACT_CUSTOMER_WRITE', 'CONTACT_SUPPLIER_WRITE', 'CONTACT_WRITE')")
	@GetMapping("import/template")
	public ResponseEntity<byte[]> downloadContactImportTemplate() {
		byte[] bytes = contactImportService.downloadTemplate();
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"merra-contacts-import-template.xlsx\"")
				.contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.body(bytes);
	}

}
