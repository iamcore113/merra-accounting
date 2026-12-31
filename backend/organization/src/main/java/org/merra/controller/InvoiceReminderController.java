package org.merra.controller;

import java.util.List;
import java.util.UUID;

import org.merra.api.ApiResponse;
import org.merra.dto.BulkUpdateContactReminderExclusionsRequest;
import org.merra.dto.InvoiceReminderContactResponse;
import org.merra.dto.InvoiceReminderSettingsResponse;
import org.merra.dto.UpdateContactReminderExclusionRequest;
import org.merra.dto.UpdateInvoiceReminderSettingsRequest;
import org.merra.services.InvoiceReminderService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;

/**
 * REST endpoints for organization invoice reminder settings and customer contact exclusions.
 * Restricted to {@code ADMINISTRATOR} and {@code STANDARD} organization members.
 */
@RestController
@RequestMapping("api/business/organization/invoice-reminders/")
public class InvoiceReminderController {

    private final InvoiceReminderService invoiceReminderService;

    public InvoiceReminderController(InvoiceReminderService invoiceReminderService) {
        this.invoiceReminderService = invoiceReminderService;
    }

    @PreAuthorize("hasAuthority('ORG_INVOICE_REMINDERS_READ')")
    @Operation(summary = "Get invoice reminder settings for the current organization")
    @GetMapping("settings")
    public ResponseEntity<ApiResponse<InvoiceReminderSettingsResponse>> getSettings() {
        return ResponseEntity.ok(new ApiResponse<>(
                "Invoice reminder settings retrieved successfully.",
                true,
                HttpStatus.OK,
                invoiceReminderService.getSettings()));
    }

    @PreAuthorize("hasAuthority('ORG_INVOICE_REMINDERS_MANAGE')")
    @Operation(summary = "Update invoice reminder settings for the current organization")
    @PutMapping("settings")
    public ResponseEntity<ApiResponse<InvoiceReminderSettingsResponse>> updateSettings(
            @Valid @RequestBody UpdateInvoiceReminderSettingsRequest request) {
        return ResponseEntity.ok(new ApiResponse<>(
                "Invoice reminder settings updated successfully.",
                true,
                HttpStatus.OK,
                invoiceReminderService.updateSettings(request)));
    }

    @PreAuthorize("hasAuthority('ORG_INVOICE_REMINDERS_READ')")
    @Operation(summary = "List customer contacts and their invoice reminder exclusion status")
    @GetMapping("contacts")
    public ResponseEntity<ApiResponse<List<InvoiceReminderContactResponse>>> getCustomerContacts() {
        return ResponseEntity.ok(new ApiResponse<>(
                "Customer contacts for invoice reminders retrieved successfully.",
                true,
                HttpStatus.OK,
                invoiceReminderService.getCustomerContacts()));
    }

    @PreAuthorize("hasAuthority('ORG_INVOICE_REMINDERS_MANAGE')")
    @Operation(summary = "Exclude or include an individual customer contact from invoice reminders")
    @PatchMapping("contacts/{contactId}/exclusion")
    public ResponseEntity<ApiResponse<InvoiceReminderContactResponse>> setContactExclusion(
            @PathVariable("contactId") UUID contactId,
            @Valid @RequestBody UpdateContactReminderExclusionRequest request) {
        return ResponseEntity.ok(new ApiResponse<>(
                "Customer contact invoice reminder preference updated successfully.",
                true,
                HttpStatus.OK,
                invoiceReminderService.setContactExclusion(contactId, Boolean.TRUE.equals(request.excluded()))));
    }

    @PreAuthorize("hasAuthority('ORG_INVOICE_REMINDERS_MANAGE')")
    @Operation(summary = "Bulk update which customer contacts are excluded from invoice reminders")
    @PutMapping("contacts/exclusions")
    public ResponseEntity<ApiResponse<List<InvoiceReminderContactResponse>>> bulkSetContactExclusions(
            @Valid @RequestBody BulkUpdateContactReminderExclusionsRequest request) {
        return ResponseEntity.ok(new ApiResponse<>(
                "Customer contact invoice reminder exclusions updated successfully.",
                true,
                HttpStatus.OK,
                invoiceReminderService.bulkSetContactExclusions(request.excludedContactIds())));
    }
}
