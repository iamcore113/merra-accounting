import { Component, ChangeDetectorRef, inject } from '@angular/core';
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
import { DialogModule } from 'primeng/dialog';
import { TooltipModule } from 'primeng/tooltip';
import { IconFieldModule } from 'primeng/iconfield';
import { InputIconModule } from 'primeng/inputicon';
import { MessageService } from 'primeng/api';

import { ContactService } from '../../../../shared/services/contact-service';
import {
  ContactImportCommitResponse,
  ContactImportDuplicateStrategy,
  ContactImportParseResponse,
  ContactImportPreviewResponse,
  ContactImportPreviewRow,
  ContactImportRowCandidate,
  ImportColumnDto,
  ImportTargetFieldDto,
} from '../../../../shared/models/contacts';

type ReviewFilter = 'ALL' | 'READY' | 'WARNING' | 'DUPLICATE' | 'ERROR';
type DefaultContactType = 'ALL' | 'CUSTOMER' | 'SUPPLIER' | 'BOTH';

interface SelectOption<T = string> {
  label: string;
  value: T;
}

@Component({
  selector: 'app-import-contacts',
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
    DialogModule,
    TooltipModule,
    IconFieldModule,
    InputIconModule,
  ],
  templateUrl: './import-contacts.html',
  styleUrl: './import-contacts.scss',
})
export class ImportContacts {
  private readonly contactService = inject(ContactService);
  private readonly messageService = inject(MessageService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);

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
  parseResult: ContactImportParseResponse | null = null;
  selectedSheetName = '';
  headerRowIndex = 1;
  uploadError: string | null = null;

  // Step 2: Field mapping & defaults
  fieldMappings: Record<string, number | null> = {};
  autoMatchedFields = new Set<string>();
  defaultContactType: DefaultContactType = 'ALL';
  defaultContactStatus: 'ACTIVE' | 'ARCHIVED' = 'ACTIVE';
  duplicateStrategy: ContactImportDuplicateStrategy = 'SKIP';

  readonly contactTypeOptions: SelectOption<DefaultContactType>[] = [
    { label: 'All', value: 'ALL' },
    { label: 'Customer', value: 'CUSTOMER' },
    { label: 'Supplier', value: 'SUPPLIER' },
    { label: 'Both (Customer & Supplier)', value: 'BOTH' },
  ];

  readonly statusOptions: SelectOption<'ACTIVE' | 'ARCHIVED'>[] = [
    { label: 'Active', value: 'ACTIVE' },
    { label: 'Archived', value: 'ARCHIVED' },
  ];

  readonly duplicateStrategyOptions: SelectOption<ContactImportDuplicateStrategy>[] = [
    { label: 'Skip duplicates (recommended)', value: 'SKIP' },
    { label: 'Block import on duplicates', value: 'FAIL' },
  ];

  readonly editContactTypeOptions: SelectOption<string>[] = [
    { label: 'Customer', value: 'customer' },
    { label: 'Supplier', value: 'supplier' },
    { label: 'Both', value: 'both' },
  ];

  // Step 3: Review & Import state
  candidates: ContactImportRowCandidate[] = [];
  previewResult: ContactImportPreviewResponse | null = null;
  selectedRowNumbers = new Set<number>();
  reviewFilter: ReviewFilter = 'ALL';
  reviewSearch = '';

  // Inline row edit dialog
  showEditDialog = false;
  editingRow: ContactImportRowCandidate | null = null;
  editingPreviewMessages: { errors: string[]; warnings: string[]; duplicateFields: string[] } = {
    errors: [],
    warnings: [],
    duplicateFields: [],
  };

  // Completion state
  commitResult: ContactImportCommitResponse | null = null;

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

  get targetFields(): ImportTargetFieldDto[] {
    return this.parseResult?.targetFields || [];
  }

  get hasNameMapping(): boolean {
    return (
      this.fieldMappings['name'] != null ||
      this.fieldMappings['firstName'] != null ||
      this.fieldMappings['lastName'] != null
    );
  }

  get duplicateMappedColumns(): string[] {
    const counts = new Map<number, string[]>();
    for (const field of this.targetFields) {
      const colIdx = this.fieldMappings[field.key];
      if (colIdx == null) continue;
      const list = counts.get(colIdx) || [];
      list.push(field.label);
      counts.set(colIdx, list);
    }
    const warnings: string[] = [];
    counts.forEach((labels, colIdx) => {
      if (labels.length > 1) {
        const colHeader = this.getColumnByIndex(colIdx)?.header || `Column ${colIdx + 1}`;
        warnings.push(`"${colHeader}" is mapped to: ${labels.join(', ')}`);
      }
    });
    return warnings;
  }

  get filteredPreviewRows(): ContactImportPreviewRow[] {
    if (!this.previewResult) {
      return [];
    }
    const q = this.reviewSearch.trim().toLowerCase();
    return this.previewResult.rows.filter((row) => {
      if (this.reviewFilter !== 'ALL') {
        if (this.reviewFilter === 'READY' && row.status !== 'READY') return false;
        if (this.reviewFilter === 'WARNING' && row.status !== 'WARNING') return false;
        if (this.reviewFilter === 'DUPLICATE' && !row.duplicate) return false;
        if (this.reviewFilter === 'ERROR' && row.status !== 'ERROR') return false;
      }
      if (!q) return true;
      return (
        (row.name && row.name.toLowerCase().includes(q)) ||
        (row.accountNumber && row.accountNumber.toLowerCase().includes(q)) ||
        (row.emailAddress && row.emailAddress.toLowerCase().includes(q)) ||
        (row.ccEmail && row.ccEmail.toLowerCase().includes(q)) ||
        (row.relationshipLabel && row.relationshipLabel.toLowerCase().includes(q))
      );
    });
  }

  get selectedCount(): number {
    return this.selectedRowNumbers.size;
  }

  get allValidSelected(): boolean {
    if (!this.previewResult) return false;
    const selectableRows = this.previewResult.rows.filter((r) => r.selectable);
    return selectableRows.length > 0 && selectableRows.every((r) => this.selectedRowNumbers.has(r.rowNumber));
  }

  get hasSelectableRows(): boolean {
    return !!this.previewResult?.rows.some((r) => r.selectable);
  }

  getColumnByIndex(index: number | null | undefined): ImportColumnDto | undefined {
    if (index == null || !this.parseResult) return undefined;
    return this.parseResult.columns.find((c) => c.index === index);
  }

  getSampleValuesForField(fieldKey: string): string[] {
    const colIdx = this.fieldMappings[fieldKey];
    return this.getColumnByIndex(colIdx)?.sampleValues || [];
  }

  onMappingChange(fieldKey: string, value: number | null): void {
    this.fieldMappings[fieldKey] = value;
    this.autoMatchedFields.delete(fieldKey);
  }

  // --- Step 1: File selection & parsing ---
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
    const file = event.dataTransfer?.files?.[0];
    if (file) {
      this.handleFileSelected(file);
    }
  }

  onFileInputChange(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (file) {
      this.handleFileSelected(file);
    }
    input.value = '';
  }

  private handleFileSelected(file: File): void {
    this.uploadError = null;
    const lower = file.name.toLowerCase();
    if (!this.allowedExtensions.some((ext) => lower.endsWith(ext))) {
      this.uploadError = 'Unsupported file type. Please select an .xlsx, .xls, or .csv file.';
      return;
    }
    if (file.size === 0) {
      this.uploadError = 'The selected file is empty.';
      return;
    }
    if (file.size > this.maxFileSizeBytes) {
      this.uploadError = 'File exceeds the 5 MB upload limit.';
      return;
    }

    this.selectedFile = file;
    this.headerRowIndex = 1;
    this.selectedSheetName = '';
    this.parseSelectedFile();
  }

  parseSelectedFile(sheetName?: string): void {
    if (!this.selectedFile) return;
    this.isParsing = true;
    this.uploadError = null;

    this.contactService
      .parseContactImportFile(this.selectedFile, sheetName || undefined, this.headerRowIndex || 1)
      .subscribe({
        next: (res) => {
          this.isParsing = false;
          if (res.success && res.data) {
            this.parseResult = res.data;
            this.selectedSheetName = res.data.selectedSheet;
            this.headerRowIndex = res.data.headerRowIndex;
            this.applySuggestedMappings(res.data);
            this.commitResult = null;
          } else {
            this.uploadError = res.message || 'Unable to parse spreadsheet.';
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isParsing = false;
          this.parseResult = null;
          this.uploadError = err.error?.message || err.message || 'Failed to parse spreadsheet.';
          this.cdr.markForCheck();
        },
      });
  }

  onSheetChange(sheetName: string): void {
    this.selectedSheetName = sheetName;
    this.parseSelectedFile(sheetName);
  }

  reparseWithHeaderRow(): void {
    if (!this.selectedFile) return;
    if (!this.headerRowIndex || this.headerRowIndex < 1) {
      this.headerRowIndex = 1;
    }
    this.parseSelectedFile(this.selectedSheetName);
  }

  clearFile(): void {
    this.selectedFile = null;
    this.parseResult = null;
    this.fieldMappings = {};
    this.autoMatchedFields.clear();
    this.candidates = [];
    this.previewResult = null;
    this.selectedRowNumbers.clear();
    this.uploadError = null;
    this.commitResult = null;
    this.activeStep = 1;
  }

  private applySuggestedMappings(parsed: ContactImportParseResponse): void {
    this.fieldMappings = {};
    this.autoMatchedFields.clear();
    for (const field of parsed.targetFields) {
      const suggested = parsed.suggestedMappings[field.key];
      if (suggested !== undefined) {
        this.fieldMappings[field.key] = suggested;
        this.autoMatchedFields.add(field.key);
      } else {
        this.fieldMappings[field.key] = null;
      }
    }
  }

  downloadTemplate(): void {
    this.isDownloadingTemplate = true;
    this.contactService.downloadContactImportTemplate().subscribe({
      next: (blob) => {
        this.isDownloadingTemplate = false;
        const url = window.URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = url;
        anchor.download = 'merra-contacts-import-template.xlsx';
        anchor.click();
        window.URL.revokeObjectURL(url);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isDownloadingTemplate = false;
        this.messageService.add({
          severity: 'error',
          summary: 'Download Failed',
          detail: err.error?.message || 'Could not download starter template.',
        });
        this.cdr.markForCheck();
      },
    });
  }

  goToStep2(): void {
    if (!this.parseResult) return;
    this.activeStep = 2;
  }

  // --- Step 2 -> Step 3: Build candidates & run preview ---
  buildCandidatesFromMapping(): ContactImportRowCandidate[] {
    if (!this.parseResult) return [];
    const headerRowOffset = this.parseResult.headerRowIndex;
    return this.parseResult.rows.map((row, idx) => {
      const getVal = (fieldKey: string): string | null => {
        const colIdx = this.fieldMappings[fieldKey];
        if (colIdx == null) return null;
        const raw = row[colIdx];
        return raw !== undefined && raw !== null && raw.trim() !== '' ? raw.trim() : null;
      };
      return {
        rowNumber: headerRowOffset + idx + 1,
        name: getVal('name'),
        firstName: getVal('firstName'),
        lastName: getVal('lastName'),
        emailAddress: getVal('emailAddress'),
        ccEmail: getVal('ccEmail'),
        accountNumber: getVal('accountNumber'),
        relationship: getVal('relationship'),
        isCustomer: getVal('isCustomer'),
        isSupplier: getVal('isSupplier'),
        taxNumber: getVal('taxNumber'),
        companyNumber: getVal('companyNumber'),
        contactStatus: getVal('contactStatus'),
        excludeFromInvoiceReminders: getVal('excludeFromInvoiceReminders'),
      };
    });
  }

  goToStep3Preview(): void {
    if (!this.hasNameMapping) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Mapping Required',
        detail: 'Map Contact / Business Name (or First Name / Last Name) before reviewing.',
      });
      return;
    }

    this.candidates = this.buildCandidatesFromMapping();
    if (!this.candidates.length) {
      this.messageService.add({
        severity: 'warn',
        summary: 'No Rows',
        detail: 'No data rows were found to preview.',
      });
      return;
    }
    this.runPreview(true);
  }

  runPreview(autoSelectValid = false, newlyFixedRowNumber?: number): void {
    this.isPreviewing = true;
    const defaultIsCustomer =
      this.defaultContactType === 'ALL' ||
      this.defaultContactType === 'CUSTOMER' ||
      this.defaultContactType === 'BOTH';
    const defaultIsSupplier =
      this.defaultContactType === 'SUPPLIER' || this.defaultContactType === 'BOTH';

    this.contactService
      .previewContactImport({
        rows: this.candidates,
        defaultIsCustomer,
        defaultIsSupplier,
        defaultContactStatus: this.defaultContactStatus,
        duplicateStrategy: this.duplicateStrategy,
      })
      .subscribe({
        next: (res) => {
          this.isPreviewing = false;
          if (res.success && res.data) {
            this.previewResult = res.data;
            if (autoSelectValid) {
              this.selectAllValid();
            } else {
              // Remove any previously selected rows that are no longer selectable
              const nextSelection = new Set<number>();
              for (const r of res.data.rows) {
                if (r.selectable && (this.selectedRowNumbers.has(r.rowNumber) || r.rowNumber === newlyFixedRowNumber)) {
                  nextSelection.add(r.rowNumber);
                }
              }
              this.selectedRowNumbers = nextSelection;
            }
            this.activeStep = 3;
          } else {
            this.messageService.add({
              severity: 'error',
              summary: 'Preview Failed',
              detail: res.message || 'Could not validate mapped contact rows.',
            });
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isPreviewing = false;
          this.messageService.add({
            severity: 'error',
            summary: 'Preview Failed',
            detail: err.error?.message || err.message || 'Could not validate mapped contact rows.',
          });
          this.cdr.markForCheck();
        },
      });
  }

  onDuplicateStrategyChange(): void {
    if (this.activeStep === 3 && this.candidates.length > 0) {
      this.runPreview(false);
    }
  }

  // --- Step 3: Row selection ---
  isRowSelected(rowNumber: number): boolean {
    return this.selectedRowNumbers.has(rowNumber);
  }

  toggleRowSelection(row: ContactImportPreviewRow, checked: boolean): void {
    if (!row.selectable) return;
    if (checked) {
      this.selectedRowNumbers.add(row.rowNumber);
    } else {
      this.selectedRowNumbers.delete(row.rowNumber);
    }
  }

  toggleSelectAllValid(checked: boolean): void {
    if (checked) {
      this.selectAllValid();
    } else {
      this.clearSelection();
    }
  }

  selectAllValid(): void {
    const next = new Set<number>();
    for (const row of this.previewResult?.rows || []) {
      if (row.selectable) {
        next.add(row.rowNumber);
      }
    }
    this.selectedRowNumbers = next;
  }

  clearSelection(): void {
    this.selectedRowNumbers = new Set<number>();
  }

  // --- Step 3: Inline row editing (especially for fixing duplicates / typos) ---
  openEditRow(row: ContactImportPreviewRow): void {
    const existing = this.candidates.find((c) => c.rowNumber === row.rowNumber);
    const derivedRel =
      row.isCustomer && row.isSupplier ? 'both' : row.isSupplier ? 'supplier' : 'customer';

    this.editingRow = {
      rowNumber: row.rowNumber,
      name: existing?.name ?? row.name ?? '',
      firstName: existing?.firstName ?? row.firstName ?? '',
      lastName: existing?.lastName ?? row.lastName ?? '',
      emailAddress: existing?.emailAddress ?? row.emailAddress ?? '',
      ccEmail: existing?.ccEmail ?? row.ccEmail ?? '',
      accountNumber: existing?.accountNumber ?? row.accountNumber ?? '',
      relationship: existing?.relationship || derivedRel,
      isCustomer: null,
      isSupplier: null,
      taxNumber: existing?.taxNumber ?? row.taxNumber ?? '',
      companyNumber: existing?.companyNumber ?? row.companyNumber ?? '',
      contactStatus: existing?.contactStatus || row.contactStatus || this.defaultContactStatus,
      excludeFromInvoiceReminders: String(row.excludeFromInvoiceReminders),
    };
    this.editingPreviewMessages = {
      errors: row.errors || [],
      warnings: row.warnings || [],
      duplicateFields: row.duplicateFields || [],
    };
    this.showEditDialog = true;
  }

  closeEditDialog(): void {
    this.showEditDialog = false;
    this.editingRow = null;
  }

  saveEditedRow(): void {
    if (!this.editingRow) return;
    const edited = { ...this.editingRow };
    const idx = this.candidates.findIndex((c) => c.rowNumber === edited.rowNumber);
    if (idx !== -1) {
      this.candidates[idx] = edited;
    }
    this.showEditDialog = false;
    this.editingRow = null;
    this.runPreview(false, edited.rowNumber);
  }

  // --- Step 3: Commit ---
  commitImport(): void {
    const selectedCandidates = this.candidates.filter((c) => this.selectedRowNumbers.has(c.rowNumber));
    if (!selectedCandidates.length) {
      this.messageService.add({
        severity: 'warn',
        summary: 'No Contacts Selected',
        detail: 'Please select at least one valid contact row to import.',
      });
      return;
    }

    this.isCommitting = true;
    const defaultIsCustomer =
      this.defaultContactType === 'ALL' ||
      this.defaultContactType === 'CUSTOMER' ||
      this.defaultContactType === 'BOTH';
    const defaultIsSupplier =
      this.defaultContactType === 'SUPPLIER' || this.defaultContactType === 'BOTH';

    this.contactService
      .commitContactImport({
        rows: selectedCandidates,
        defaultIsCustomer,
        defaultIsSupplier,
        defaultContactStatus: this.defaultContactStatus,
        duplicateStrategy: this.duplicateStrategy,
      })
      .subscribe({
        next: (res) => {
          this.isCommitting = false;
          if (res.success && res.data) {
            this.commitResult = res.data;
            this.messageService.add({
              severity: 'success',
              summary: 'Import Complete',
              detail: `Imported ${res.data.importedCount} contact${res.data.importedCount === 1 ? '' : 's'}.`,
            });
          } else {
            this.messageService.add({
              severity: 'error',
              summary: 'Import Failed',
              detail: res.message || 'Could not complete contact import.',
            });
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isCommitting = false;
          this.messageService.add({
            severity: 'error',
            summary: 'Import Failed',
            detail: err.error?.message || err.message || 'Could not complete contact import.',
          });
          this.cdr.markForCheck();
        },
      });
  }

  formatFileSize(bytes: number): string {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  getRowStatusSeverity(status: string): 'success' | 'warn' | 'danger' | 'secondary' | 'info' {
    switch (status) {
      case 'READY':
      case 'IMPORTED':
        return 'success';
      case 'WARNING':
      case 'DUPLICATE':
      case 'SKIPPED':
        return 'warn';
      case 'ERROR':
      case 'FAILED':
        return 'danger';
      default:
        return 'info';
    }
  }

  getRowMessages(row: ContactImportPreviewRow): string {
    return [...(row.errors || []), ...(row.warnings || [])].join(' • ');
  }

  getContactTypeClass(row: ContactImportPreviewRow): string {
    if (row.isCustomer && row.isSupplier) return 'rel-both';
    if (row.isSupplier) return 'rel-supplier';
    return 'rel-customer';
  }

  goToContacts(): void {
    this.router.navigate(['/main/contacts']);
  }
}
