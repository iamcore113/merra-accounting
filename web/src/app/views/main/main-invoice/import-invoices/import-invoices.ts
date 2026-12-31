import { Component, OnInit, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterModule } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { StepperModule } from 'primeng/stepper';
import { SelectModule } from 'primeng/select';
import { TableModule } from 'primeng/table';
import { TagModule } from 'primeng/tag';
import { CheckboxModule } from 'primeng/checkbox';
import { InputTextModule } from 'primeng/inputtext';
import { InputNumberModule } from 'primeng/inputnumber';
import { DrawerModule } from 'primeng/drawer';
import { TooltipModule } from 'primeng/tooltip';
import { IconFieldModule } from 'primeng/iconfield';
import { InputIconModule } from 'primeng/inputicon';
import { MessageService } from 'primeng/api';

import { InvoiceService } from '../../../../shared/services/invoice-service';
import { ContactService } from '../../../../shared/services/contact-service';
import { ContactsByOrganizationResponse } from '../../../../shared/models/contacts';
import {
  InvoiceImportColumnDto,
  InvoiceImportCommitResponse,
  InvoiceImportDuplicateStrategy,
  InvoiceImportParseResponse,
  InvoiceImportPreviewResponse,
  InvoiceImportPreviewRow,
  InvoiceImportRowCandidate,
  InvoiceImportTargetFieldDto,
} from '../../../../shared/models/invoice';

type ReviewFilter = 'ALL' | 'READY' | 'WARNING' | 'DUPLICATE' | 'ERROR';
type DefaultInvoiceType = 'FROM_FILE' | 'CUSTOMER' | 'SUPPLIER';

interface SelectOption<T = string> {
  label: string;
  value: T;
}

@Component({
  selector: 'app-import-invoices',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    ButtonModule,
    StepperModule,
    SelectModule,
    TableModule,
    TagModule,
    CheckboxModule,
    InputTextModule,
    InputNumberModule,
    DrawerModule,
    TooltipModule,
    IconFieldModule,
    InputIconModule,
  ],
  templateUrl: './import-invoices.html',
  styleUrl: './import-invoices.scss',
})
export class ImportInvoices implements OnInit {
  private readonly invoiceService = inject(InvoiceService);
  private readonly contactService = inject(ContactService);
  private readonly messageService = inject(MessageService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);

  organizationContacts: ContactsByOrganizationResponse[] = [];
  isCreatingContact = false;

  readonly maxFileSizeBytes = 5 * 1024 * 1024;
  readonly allowedExtensions = ['.xlsx', '.xls', '.csv'];

  activeStep = 1;
  isDragging = false;
  isParsing = false;
  isDownloadingTemplate = false;
  isPreviewing = false;
  isCommitting = false;

  // Step 1: Upload state
  selectedFile: File | null = null;
  parseResult: InvoiceImportParseResponse | null = null;
  selectedSheetName = '';
  headerRowIndex = 1;
  uploadError: string | null = null;

  // Step 2: Field mapping & defaults
  fieldMappings: Record<string, number | null> = {};
  autoMatchedFields = new Set<string>();
  defaultInvoiceType: DefaultInvoiceType = 'FROM_FILE';
  defaultStatus: 'DRAFT' | 'SUBMITTED' | 'AUTHORISED' = 'DRAFT';
  defaultLineAmountType: 'FROM_FILE' | 'EXCLUSIVE' | 'INCLUSIVE' | 'NO_TAX' = 'FROM_FILE';
  defaultAccountCode = '';
  duplicateStrategy: InvoiceImportDuplicateStrategy = 'SKIP';

  readonly invoiceTypeOptions: SelectOption<DefaultInvoiceType>[] = [
    { label: 'Use file column (Customer or Supplier)', value: 'FROM_FILE' },
    { label: 'Customer Invoice (Sales)', value: 'CUSTOMER' },
    { label: 'Supplier Invoice (Bills)', value: 'SUPPLIER' },
  ];

  readonly editInvoiceTypeOptions: SelectOption<string>[] = [
    { label: 'Customer', value: 'CUSTOMER' },
    { label: 'Supplier', value: 'SUPPLIER' },
  ];

  readonly statusOptions: SelectOption<'DRAFT' | 'SUBMITTED' | 'AUTHORISED'>[] = [
    { label: 'Draft', value: 'DRAFT' },
    { label: 'Submitted', value: 'SUBMITTED' },
    { label: 'Authorised', value: 'AUTHORISED' },
  ];

  readonly lineAmountTypeOptions: SelectOption<'FROM_FILE' | 'EXCLUSIVE' | 'INCLUSIVE' | 'NO_TAX'>[] = [
    { label: 'Use file column (fallback: Tax Exclusive)', value: 'FROM_FILE' },
    { label: 'Tax Exclusive', value: 'EXCLUSIVE' },
    { label: 'Tax Inclusive', value: 'INCLUSIVE' },
    { label: 'No Tax', value: 'NO_TAX' },
  ];

  readonly duplicateStrategyOptions: SelectOption<InvoiceImportDuplicateStrategy>[] = [
    { label: 'Skip duplicate invoice numbers (recommended)', value: 'SKIP' },
    { label: 'Block import on duplicates', value: 'FAIL' },
  ];

  // Step 3: Review & Import state
  candidates: InvoiceImportRowCandidate[] = [];
  previewResult: InvoiceImportPreviewResponse | null = null;
  selectedRowNumbers = new Set<number>();
  reviewFilter: ReviewFilter = 'ALL';
  reviewSearch = '';

  // Inline row edit dialog
  showEditDialog = false;
  editingRow: InvoiceImportRowCandidate | null = null;
  editingPreviewMessages: { errors: string[]; warnings: string[]; duplicateFields: string[] } = {
    errors: [],
    warnings: [],
    duplicateFields: [],
  };

  // Completion state
  commitResult: InvoiceImportCommitResponse | null = null;

  ngOnInit(): void {
    this.loadOrganizationContacts();
  }

  private loadOrganizationContacts(): void {
    this.contactService.getAllContacts().subscribe({
      next: (res) => {
        if (res && res.success && 'data' in res && Array.isArray(res.data)) {
          this.organizationContacts = res.data;
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.organizationContacts = [];
      },
    });
  }

  get contactPickerOptions(): SelectOption<string>[] {
    return this.organizationContacts.map((c) => {
      const roles: string[] = [];
      if (c.isCustomer) roles.push('Customer');
      if (c.isSupplier) roles.push('Supplier');
      const roleLabel = roles.length ? ` (${roles.join(' & ')})` : '';
      return {
        label: `${c.contactName}${roleLabel}`,
        value: c.contactName,
      };
    });
  }

  get canQuickCreateEditingContact(): boolean {
    if (!this.editingRow || !this.editingRow.contact.trim() || this.isCreatingContact) {
      return false;
    }
    const target = this.editingRow.contact.trim().toLowerCase();
    const exists = this.organizationContacts.some(
      (c) =>
        c.contactName.trim().toLowerCase() === target ||
        (c.accountNumber || '').trim().toLowerCase() === target
    );
    return !exists;
  }

  get sheetOptions(): SelectOption<string>[] {
    return (this.parseResult?.sheetNames || []).map((name) => ({ label: name, value: name }));
  }

  get columnOptions(): SelectOption<number | null>[] {
    const base: SelectOption<number | null>[] = [{ label: '— Do not import —', value: null }];
    if (!this.parseResult) {
      return base;
    }
    return [
      ...base,
      ...this.parseResult.columns.map((col) => ({
        label: col.header,
        value: col.index,
      })),
    ];
  }

  get targetFields(): InvoiceImportTargetFieldDto[] {
    return this.parseResult?.targetFields || [];
  }

  get mappedRequiredFieldsValid(): boolean {
    const hasContact = this.fieldMappings['contact'] !== null && this.fieldMappings['contact'] !== undefined;
    const hasDescription =
      this.fieldMappings['description'] !== null && this.fieldMappings['description'] !== undefined;
    const hasUnitAmount =
      this.fieldMappings['unitAmount'] !== null && this.fieldMappings['unitAmount'] !== undefined;
    const hasTypeOrDefault =
      this.defaultInvoiceType !== 'FROM_FILE' ||
      (this.fieldMappings['invoiceType'] !== null && this.fieldMappings['invoiceType'] !== undefined);
    const hasAccountOrDefault =
      this.defaultAccountCode.trim().length > 0 ||
      (this.fieldMappings['accountCode'] !== null && this.fieldMappings['accountCode'] !== undefined);
    return hasContact && hasDescription && hasUnitAmount && hasTypeOrDefault && hasAccountOrDefault;
  }

  get previewRows(): InvoiceImportPreviewRow[] {
    return this.previewResult?.rows || [];
  }

  get filteredPreviewRows(): InvoiceImportPreviewRow[] {
    const q = this.reviewSearch.trim().toLowerCase();
    return this.previewRows.filter((row) => {
      const matchFilter = this.reviewFilter === 'ALL' || row.rowStatus === this.reviewFilter;
      if (!matchFilter) {
        return false;
      }
      if (!q) {
        return true;
      }
      return (
        (row.invoiceNumber || '').toLowerCase().includes(q) ||
        (row.contact || '').toLowerCase().includes(q) ||
        (row.resolvedContactName || '').toLowerCase().includes(q) ||
        (row.description || '').toLowerCase().includes(q) ||
        (row.accountCode || '').toLowerCase().includes(q)
      );
    });
  }

  get selectedCount(): number {
    return this.selectedRowNumbers.size;
  }

  get selectedImportableCount(): number {
    return this.previewRows.filter(
      (r) => this.selectedRowNumbers.has(r.rowNumber) && r.rowStatus !== 'ERROR' && !r.duplicate
    ).length;
  }

  get selectedBlockedCount(): number {
    return this.previewRows.filter(
      (r) => this.selectedRowNumbers.has(r.rowNumber) && (r.rowStatus === 'ERROR' || r.duplicate)
    ).length;
  }

  get allVisibleSelected(): boolean {
    const visible = this.filteredPreviewRows;
    return visible.length > 0 && visible.every((r) => this.selectedRowNumbers.has(r.rowNumber));
  }

  get canCommitImport(): boolean {
    if (this.isCommitting || this.selectedCount === 0) {
      return false;
    }
    if (this.duplicateStrategy === 'FAIL' && this.selectedBlockedCount > 0) {
      return false;
    }
    return this.selectedImportableCount > 0;
  }

  // --- Step 1: File Upload ---

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging = true;
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging = false;
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging = false;
    const files = event.dataTransfer?.files;
    if (files && files.length > 0) {
      this.handleFileSelected(files[0]);
    }
  }

  onFileInputChange(event: Event): void {
    const input = event.target as HTMLInputElement;
    if (input.files && input.files.length > 0) {
      this.handleFileSelected(input.files[0]);
      input.value = '';
    }
  }

  handleFileSelected(file: File): void {
    this.uploadError = null;
    const lowerName = file.name.toLowerCase();
    const hasValidExt = this.allowedExtensions.some((ext) => lowerName.endsWith(ext));
    if (!hasValidExt) {
      this.uploadError = 'Unsupported file format. Please upload an .xlsx, .xls, or .csv file.';
      return;
    }
    if (file.size === 0) {
      this.uploadError = 'The selected file is empty.';
      return;
    }
    if (file.size > this.maxFileSizeBytes) {
      this.uploadError = 'File exceeds the 5 MB size limit.';
      return;
    }

    this.selectedFile = file;
    this.selectedSheetName = '';
    this.headerRowIndex = 1;
    this.commitResult = null;
    this.parseSelectedFile();
  }

  parseSelectedFile(): void {
    if (!this.selectedFile) {
      return;
    }
    this.isParsing = true;
    this.uploadError = null;

    this.invoiceService
      .parseInvoiceImportFile(this.selectedFile, this.selectedSheetName || undefined, this.headerRowIndex)
      .subscribe({
        next: (res) => {
          this.isParsing = false;
          if (res.success && res.data) {
            this.parseResult = res.data;
            this.selectedSheetName = res.data.selectedSheet;
            this.headerRowIndex = res.data.headerRowIndex;
            this.applySuggestedMappings(res.data);
          } else {
            this.uploadError = res.message || 'Unable to parse spreadsheet.';
            this.parseResult = null;
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isParsing = false;
          this.parseResult = null;
          this.uploadError = err?.error?.message || 'Failed to parse spreadsheet. Check file format and header row.';
          this.cdr.markForCheck();
        },
      });
  }

  onSheetOrHeaderChange(): void {
    if (this.selectedFile) {
      this.parseSelectedFile();
    }
  }

  clearFile(): void {
    this.selectedFile = null;
    this.parseResult = null;
    this.uploadError = null;
    this.fieldMappings = {};
    this.autoMatchedFields.clear();
    this.candidates = [];
    this.previewResult = null;
    this.selectedRowNumbers.clear();
    this.commitResult = null;
    this.activeStep = 1;
  }

  downloadTemplate(): void {
    this.isDownloadingTemplate = true;
    this.invoiceService.downloadInvoiceImportTemplate().subscribe({
      next: (blob) => {
        this.isDownloadingTemplate = false;
        const url = window.URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = 'merra-invoices-import-template.xlsx';
        link.click();
        window.URL.revokeObjectURL(url);
        this.cdr.markForCheck();
      },
      error: () => {
        this.isDownloadingTemplate = false;
        this.messageService.add({
          severity: 'error',
          summary: 'Download Failed',
          detail: 'Could not download the invoice import template.',
        });
        this.cdr.markForCheck();
      },
    });
  }

  // --- Step 2: Field Mapping ---

  private applySuggestedMappings(parsed: InvoiceImportParseResponse): void {
    const nextMappings: Record<string, number | null> = {};
    const autoSet = new Set<string>();

    for (const field of parsed.targetFields) {
      const suggested = parsed.suggestedMappings?.[field.key];
      if (suggested !== undefined && suggested !== null) {
        nextMappings[field.key] = suggested;
        autoSet.add(field.key);
      } else {
        nextMappings[field.key] = null;
      }
    }
    this.fieldMappings = nextMappings;
    this.autoMatchedFields = autoSet;
  }

  getSamplePreviewForField(fieldKey: string): string[] {
    const colIndex = this.fieldMappings[fieldKey];
    if (colIndex === null || colIndex === undefined || !this.parseResult) {
      return [];
    }
    const col: InvoiceImportColumnDto | undefined = this.parseResult.columns.find((c) => c.index === colIndex);
    return col?.sampleValues || [];
  }

  isFieldAutoMatched(fieldKey: string): boolean {
    return this.autoMatchedFields.has(fieldKey) && this.fieldMappings[fieldKey] !== null;
  }

  onMappingChanged(fieldKey: string): void {
    this.autoMatchedFields.delete(fieldKey);
  }

  proceedToReview(): void {
    if (!this.parseResult || !this.mappedRequiredFieldsValid) {
      return;
    }

    const headerOffset = this.parseResult.headerRowIndex;
    this.candidates = this.parseResult.rows.map((rowMap, idx) => ({
      rowNumber: headerOffset + idx + 1,
      invoiceType: this.readMappedValue(rowMap, 'invoiceType'),
      invoiceNumber: this.readMappedValue(rowMap, 'invoiceNumber'),
      contact: this.readMappedValue(rowMap, 'contact'),
      issueDate: this.readMappedValue(rowMap, 'issueDate'),
      dueDate: this.readMappedValue(rowMap, 'dueDate'),
      status: this.readMappedValue(rowMap, 'status'),
      lineAmountType: this.readMappedValue(rowMap, 'lineAmountType'),
      description: this.readMappedValue(rowMap, 'description'),
      quantity: this.readMappedValue(rowMap, 'quantity'),
      unitAmount: this.readMappedValue(rowMap, 'unitAmount'),
      accountCode: this.readMappedValue(rowMap, 'accountCode'),
      taxType: this.readMappedValue(rowMap, 'taxType'),
      discountRate: this.readMappedValue(rowMap, 'discountRate'),
      reference: this.readMappedValue(rowMap, 'reference'),
      note: this.readMappedValue(rowMap, 'note'),
    }));

    this.runPreview(true);
  }

  private readMappedValue(rowMap: Record<number, string>, fieldKey: string): string {
    const colIndex = this.fieldMappings[fieldKey];
    if (colIndex === null || colIndex === undefined) {
      return '';
    }
    return (rowMap[colIndex] ?? '').trim();
  }

  // --- Step 3: Preview & Commit ---

  runPreview(advanceStep = false, selectRowNumber?: number): void {
    if (this.candidates.length === 0) {
      return;
    }
    this.isPreviewing = true;
    this.invoiceService
      .previewInvoiceImport({
        rows: this.candidates,
        defaultInvoiceType: this.defaultInvoiceType === 'FROM_FILE' ? null : this.defaultInvoiceType,
        defaultStatus: this.defaultStatus,
        defaultLineAmountType:
          this.defaultLineAmountType === 'FROM_FILE' ? 'EXCLUSIVE' : this.defaultLineAmountType,
        defaultAccountCode: this.defaultAccountCode.trim() || null,
        duplicateStrategy: this.duplicateStrategy,
      })
      .subscribe({
        next: (res) => {
          this.isPreviewing = false;
          if (res.success && res.data) {
            this.previewResult = res.data;
            if (advanceStep) {
              this.selectedRowNumbers = new Set(
                res.data.rows
                  .filter((r) => r.rowStatus !== 'ERROR' && !r.duplicate)
                  .map((r) => r.rowNumber)
              );
              this.reviewFilter = 'ALL';
              this.reviewSearch = '';
              this.activeStep = 3;
            } else if (selectRowNumber !== undefined) {
              const updatedRow = res.data.rows.find((r) => r.rowNumber === selectRowNumber);
              if (updatedRow && updatedRow.rowStatus !== 'ERROR' && !updatedRow.duplicate) {
                this.selectedRowNumbers.add(selectRowNumber);
              } else {
                this.selectedRowNumbers.delete(selectRowNumber);
              }
            }
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isPreviewing = false;
          this.messageService.add({
            severity: 'error',
            summary: 'Preview Failed',
            detail: err?.error?.message || 'Unable to validate invoice rows.',
          });
          this.cdr.markForCheck();
        },
      });
  }

  toggleSelectRow(rowNumber: number, checked: boolean): void {
    if (checked) {
      this.selectedRowNumbers.add(rowNumber);
    } else {
      this.selectedRowNumbers.delete(rowNumber);
    }
  }

  toggleSelectAllVisible(checked: boolean): void {
    for (const row of this.filteredPreviewRows) {
      if (checked) {
        this.selectedRowNumbers.add(row.rowNumber);
      } else {
        this.selectedRowNumbers.delete(row.rowNumber);
      }
    }
  }

  isRowSelected(rowNumber: number): boolean {
    return this.selectedRowNumbers.has(rowNumber);
  }

  setReviewFilter(filter: ReviewFilter): void {
    this.reviewFilter = filter;
  }

  openEditRow(previewRow: InvoiceImportPreviewRow): void {
    const candidate = this.candidates.find((c) => c.rowNumber === previewRow.rowNumber);
    if (!candidate) {
      return;
    }
    this.editingRow = { ...candidate };
    this.editingPreviewMessages = {
      errors: previewRow.errors,
      warnings: previewRow.warnings,
      duplicateFields: previewRow.duplicateFields,
    };
    this.showEditDialog = true;
  }

  saveEditedRow(): void {
    if (!this.editingRow) {
      return;
    }
    const editedRowNumber = this.editingRow.rowNumber;
    const idx = this.candidates.findIndex((c) => c.rowNumber === editedRowNumber);
    if (idx !== -1) {
      this.candidates[idx] = { ...this.editingRow };
    }
    this.showEditDialog = false;
    this.editingRow = null;
    this.runPreview(false, editedRowNumber);
  }

  createMissingContactFromModal(): void {
    if (!this.editingRow || !this.canQuickCreateEditingContact) {
      return;
    }
    const name = this.editingRow.contact.trim();
    const isSupplier = this.editingRow.invoiceType === 'SUPPLIER';
    const isCustomer = !isSupplier;

    this.isCreatingContact = true;
    this.contactService
      .createContact({
        name,
        isCustomer,
        isSupplier,
        contactStatus: 'ACTIVE',
      })
      .subscribe({
        next: (res) => {
          this.isCreatingContact = false;
          if (res?.success) {
            this.loadOrganizationContacts();
            this.messageService.add({
              severity: 'success',
              summary: 'Contact Created',
              detail: `'${name}' was added as a ${isSupplier ? 'Supplier' : 'Customer'} contact.`,
            });
            this.saveEditedRow();
          } else {
            this.messageService.add({
              severity: 'error',
              summary: 'Create Contact Failed',
              detail: res?.message || `Could not create contact '${name}'.`,
            });
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isCreatingContact = false;
          this.messageService.add({
            severity: 'error',
            summary: 'Create Contact Failed',
            detail: err?.error?.message || `Could not create contact '${name}'.`,
          });
          this.cdr.markForCheck();
        },
      });
  }

  commitImport(): void {
    if (!this.canCommitImport) {
      return;
    }
    const selectedCandidates = this.candidates.filter((c) => this.selectedRowNumbers.has(c.rowNumber));
    this.isCommitting = true;

    this.invoiceService
      .commitInvoiceImport({
        rows: selectedCandidates,
        defaultInvoiceType: this.defaultInvoiceType === 'FROM_FILE' ? null : this.defaultInvoiceType,
        defaultStatus: this.defaultStatus,
        defaultLineAmountType:
          this.defaultLineAmountType === 'FROM_FILE' ? 'EXCLUSIVE' : this.defaultLineAmountType,
        defaultAccountCode: this.defaultAccountCode.trim() || null,
        duplicateStrategy: this.duplicateStrategy,
      })
      .subscribe({
        next: (res) => {
          this.isCommitting = false;
          if (res.success && res.data) {
            this.commitResult = res.data;
            this.messageService.add({
              severity: res.data.failedCount > 0 ? 'warn' : 'success',
              summary: 'Import Complete',
              detail: `${res.data.importedCount} row(s) imported, ${res.data.skippedCount} skipped, ${res.data.failedCount} failed.`,
            });
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isCommitting = false;
          this.messageService.add({
            severity: 'error',
            summary: 'Import Failed',
            detail: err?.error?.message || 'Could not import selected invoices.',
          });
          this.cdr.markForCheck();
        },
      });
  }

  getRowStatusSeverity(status: string): 'success' | 'warn' | 'secondary' | 'danger' | 'info' {
    switch (status) {
      case 'READY':
      case 'IMPORTED':
        return 'success';
      case 'WARNING':
        return 'warn';
      case 'DUPLICATE':
      case 'SKIPPED':
        return 'secondary';
      case 'ERROR':
      case 'FAILED':
        return 'danger';
      default:
        return 'info';
    }
  }

  getTypeLabel(type: string | null): string {
    return type === 'SUPPLIER' ? 'Supplier' : 'Customer';
  }

  getTypeSeverity(type: string | null): 'success' | 'warn' {
    return type === 'SUPPLIER' ? 'warn' : 'success';
  }

  formatFileSize(bytes: number): string {
    if (bytes < 1024) {
      return `${bytes} B`;
    }
    if (bytes < 1024 * 1024) {
      return `${(bytes / 1024).toFixed(1)} KB`;
    }
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  goToInvoices(): void {
    this.router.navigate(['/main/invoice']);
  }
}
