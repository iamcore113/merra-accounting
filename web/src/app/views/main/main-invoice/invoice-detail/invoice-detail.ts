import { Component, OnInit, ChangeDetectorRef, ElementRef, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { FormBuilder, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { TooltipModule } from 'primeng/tooltip';
import { SkeletonModule } from 'primeng/skeleton';
import { TableModule } from 'primeng/table';
import { Select, SelectModule } from 'primeng/select';
import { DatePickerModule } from 'primeng/datepicker';
import { InputTextModule } from 'primeng/inputtext';
import { TextareaModule } from 'primeng/textarea';
import { DialogModule } from 'primeng/dialog';
import { DrawerModule } from 'primeng/drawer';
import { MessageService } from 'primeng/api';

import { InvoiceService } from '../../../../shared/services/invoice-service';
import { ContactService } from '../../../../shared/services/contact-service';
import { AccountService } from '../../../../shared/services/account-service';
import { JournalService } from '../../../../shared/services/journal-service';
import { LineItemService } from '../../../../shared/services/line-item-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { InvoiceDetailResponse, InvoiceLineItemDetail } from '../../../../shared/models/invoice';
import { CatalogLineItem } from '../../../../shared/models/line-item';
import { JournalResponse } from '../../../../shared/models/journals';
import { PaymentTerms } from '../../../../shared/models/organization';
import {
  EffectivePaymentTermResolution,
  calculateDueDateFromTerm,
  formatPaymentTermSummary,
  resolveEffectivePaymentTerm,
} from '../../../../shared/utils/payment-terms.util';

export interface EditableLineItem {
  id?: string;
  lineItemId?: string | null;
  itemCode?: string | null;
  itemName?: string | null;
  isLegacyUnlocked?: boolean;
  description: string;
  quantity: number;
  unitAmount: number;
  accountCode: string;
  discountRate: number;
  taxRate: number;
  lineAmount: number;
  taxAmount: number;
  total: number;
}

export type DetailCellColumn =
  | 'item'
  | 'description'
  | 'account'
  | 'quantity'
  | 'unitAmount'
  | 'discountRate';

export interface CatalogSelectOption extends CatalogLineItem {
  displayLabel: string;
}

export interface ContactOption {
  id: string;
  name: string;
  isCustomer: boolean;
  isSupplier: boolean;
  typeInitials: 'CT' | 'SP' | 'BT' | '';
  displayName: string;
  paymentTerms?: PaymentTerms | null;
}

@Component({
  selector: 'app-invoice-detail',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    ReactiveFormsModule,
    FormsModule,
    ButtonModule,
    TagModule,
    TooltipModule,
    SkeletonModule,
    TableModule,
    SelectModule,
    DatePickerModule,
    InputTextModule,
    TextareaModule,
    DialogModule,
    DrawerModule,
  ],
  templateUrl: './invoice-detail.html',
  styleUrl: './invoice-detail.scss',
})
export class InvoiceDetail implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  private readonly invoiceService = inject(InvoiceService);
  private readonly contactService = inject(ContactService);
  private readonly accountService = inject(AccountService);
  private readonly journalService = inject(JournalService);
  private readonly lineItemService = inject(LineItemService);
  private readonly organizationService = inject(OrganizationService);
  private readonly messageService = inject(MessageService);
  private readonly cdr = inject(ChangeDetectorRef);

  invoiceId: string | null = null;
  invoice: InvoiceDetailResponse | null = null;
  invoiceJournals: JournalResponse[] = [];
  isLoading = true;
  loadError: string | null = null;

  // Edit Mode state
  isEditing = false;
  isSaving = false;
  editForm!: FormGroup;

  // Delete state
  showDeleteDialog = false;
  isDeleting = false;

  // Status Change Dialog
  showStatusDialog = false;
  isUpdatingStatus = false;
  selectedNewStatus = '';

  // Dropdowns
  contacts: ContactOption[] = [];
  invoiceTypes: { id: string; name: string }[] = [];
  catalogLineItems: CatalogSelectOption[] = [];
  orgPaymentTerms: PaymentTerms | null = null;
  activeCell: { rowIndex: number; column: DetailCellColumn } | null = null;
  @ViewChild('activeSelect') activeSelect?: Select;
  @ViewChild('activeInput') activeInput?: ElementRef<HTMLInputElement>;

  readonly lineAmountTypeOptions = [
    { label: 'Tax Exclusive', value: 'EXCLUSIVE' },
    { label: 'Tax Inclusive', value: 'INCLUSIVE' },
    { label: 'No Tax', value: 'NO_TAX' },
  ];

  readonly statusOptions = [
    { label: 'Draft', value: 'DRAFT' },
    { label: 'Submitted', value: 'SUBMITTED' },
    { label: 'Authorised', value: 'AUTHORISED' },
    { label: 'Paid', value: 'PAID' },
    { label: 'Voided', value: 'VOIDED' },
  ];

  private static readonly ALLOWED_NEXT_STATUSES: Record<string, string[]> = {
    DRAFT: ['SUBMITTED', 'AUTHORISED'],
    SUBMITTED: ['AUTHORISED'],
    AUTHORISED: ['PAID', 'VOIDED'],
    APPROVED: ['PAID', 'VOIDED'],
    PAID: [],
    VOIDED: [],
    DELETED: [],
  };

  get canEdit(): boolean {
    const s = this.invoice?.status?.toUpperCase();
    return s === 'DRAFT' || s === 'SUBMITTED' || s === 'AUTHORISED' || s === 'APPROVED';
  }

  get canEditDueDate(): boolean {
    const s = this.invoice?.status?.toUpperCase();
    return s === 'DRAFT' || s === 'SUBMITTED';
  }

  get canDelete(): boolean {
    const s = this.invoice?.status?.toUpperCase();
    return s === 'DRAFT' || s === 'SUBMITTED';
  }

  get allowedNextStatusOptions(): { label: string; value: string }[] {
    const s = this.invoice?.status?.toUpperCase() || '';
    const allowed = InvoiceDetail.ALLOWED_NEXT_STATUSES[s] ?? [];
    return this.statusOptions.filter((opt) => allowed.includes(opt.value));
  }

  get editableStatusOptions(): { label: string; value: string }[] {
    const current = this.invoice?.status?.toUpperCase() || '';
    const allowed = new Set([current, ...(InvoiceDetail.ALLOWED_NEXT_STATUSES[current] ?? [])]);
    return this.statusOptions.filter((opt) => allowed.has(opt.value));
  }

  get canChangeStatus(): boolean {
    return this.allowedNextStatusOptions.length > 0;
  }

  accountOptions = [
    { label: 'Sales Revenue (400)', value: '400' },
    { label: 'Service Income (410)', value: '410' },
    { label: 'Office Expenses (500)', value: '500' },
    { label: 'Marketing & Advertising (510)', value: '510' },
    { label: 'Cost of Goods Sold (530)', value: '530' },
    { label: 'Accounts Payable (200)', value: '200' },
  ];

  // Editable Line Items
  editableLineItems: EditableLineItem[] = [];
  editSubTotal = 0;
  editTotalTax = 0;
  editGrandTotal = 0;

  ngOnInit(): void {
    this.initForm();
    this.invoiceId = this.route.snapshot.paramMap.get('id');
    if (!this.invoiceId) {
      this.loadError = 'Invalid invoice identifier.';
      this.isLoading = false;
      return;
    }
    this.loadInvoice(this.invoiceId);
    this.loadInvoiceJournals(this.invoiceId);
    this.loadContacts();
    this.loadMetadata();
    this.loadAccounts();
    this.loadCatalogLineItems();
    this.loadOrganizationPaymentTerms();
  }

  loadOrganizationPaymentTerms(): void {
    this.organizationService.getPaymentTerms().subscribe({
      next: (res) => {
        if (res?.success && 'data' in res) {
          this.orgPaymentTerms = (res.data as PaymentTerms) || null;
          this.cdr.markForCheck();
        }
      },
      error: () => {
        this.orgPaymentTerms = null;
      },
    });
  }

  private isSelectedTypeSupplier(): boolean {
    const typeId = this.editForm?.get('invoiceType')?.value;
    const found = this.invoiceTypes.find((t) => t.id === typeId);
    const nameOrType = (found?.name || this.invoice?.type || '').toUpperCase();
    return nameOrType.includes('SUPPLIER') || nameOrType.includes('PAYABLE') || nameOrType.includes('BILL');
  }

  get effectivePaymentTermResolution(): EffectivePaymentTermResolution {
    const contactId = this.editForm?.get('contact')?.value || this.invoice?.contactId;
    const selectedContact = this.contacts.find((c) => c.id === contactId);
    return resolveEffectivePaymentTerm(
      this.orgPaymentTerms,
      selectedContact?.paymentTerms,
      this.isSelectedTypeSupplier()
    );
  }

  get activePaymentTermHint(): string | null {
    const res = this.effectivePaymentTermResolution;
    if (!res.term) return null;
    const kind = this.isSelectedTypeSupplier() ? 'bills' : 'sales';
    const prefix = res.source === 'CONTACT' ? 'Contact terms' : 'Org default';
    return `${prefix}: ${formatPaymentTermSummary(res.term, kind)}`;
  }

  applyPaymentTermsDueDate(): void {
    if (!this.canEditDueDate) return;
    const resolution = this.effectivePaymentTermResolution;
    if (!resolution.term) return;
    const issueVal = this.editForm.get('date')?.value;
    if (!issueVal) return;
    const computedDue = calculateDueDateFromTerm(issueVal, resolution.term);
    if (computedDue) {
      this.editForm.get('dueDate')?.setValue(computedDue);
      this.validateDates();
      this.cdr.markForCheck();
    }
  }

  loadCatalogLineItems(): void {
    this.lineItemService.getAll().subscribe({
      next: (res) => {
        if (res.success && Array.isArray(res.data)) {
          this.catalogLineItems = res.data.map((item) => ({
            ...item,
            quantity: Number(item.quantity) || 1,
            unitAmount: Number(item.unitAmount) || 0,
            displayLabel: item.itemCode ? `${item.itemCode} — ${item.name}` : item.name,
          }));
          this.ensureSavedSnapshotCatalogOptions();
          this.cdr.markForCheck();
        }
      },
      error: () => {
        // Non-blocking fallback
      },
    });
  }

  private ensureSavedSnapshotCatalogOptions(): void {
    if (!this.invoice?.lineItems) {
      return;
    }
    const additions: CatalogSelectOption[] = [];
    for (const li of this.invoice.lineItems) {
      if (
        li.lineItemId &&
        !this.catalogLineItems.some((c) => c.id === li.lineItemId) &&
        !additions.some((a) => a.id === li.lineItemId)
      ) {
        const fallbackName = li.itemName || li.description || 'Saved Item';
        additions.push({
          id: li.lineItemId,
          itemCode: li.itemCode || null,
          name: fallbackName,
          description: li.description || '',
          quantity: Number(li.quantity) || 1,
          unitAmount: Number(li.unitAmount) || 0,
          accountCode: li.accountCode || '400',
          displayLabel: li.itemCode ? `${li.itemCode} — ${fallbackName}` : fallbackName,
        });
      }
    }
    if (additions.length > 0) {
      this.catalogLineItems = [...this.catalogLineItems, ...additions];
    }
  }

  loadAccounts(): void {
    this.accountService.getAllAccounts().subscribe({
      next: (res) => {
        if (res.success && Array.isArray(res.data) && res.data.length > 0) {
          const active = res.data.filter((a) => a.status !== 'ARCHIVED');
          if (active.length > 0) {
            this.accountOptions = active.map((a) => ({
              label: `${a.accountName} (${a.code})`,
              value: a.code,
            }));
            this.cdr.markForCheck();
          }
        }
      },
      error: () => {
        // Keep fallback default accountOptions
      },
    });
  }

  loadInvoiceJournals(invoiceId: string): void {
    this.journalService.getJournalsByInvoiceId(invoiceId).subscribe({
      next: (res) => {
        if (res.success && Array.isArray(res.data)) {
          this.invoiceJournals = res.data;
          this.cdr.markForCheck();
        }
      },
      error: () => {
        // Non-blocking if journal endpoint returns empty/error
      },
    });
  }

  private initForm(): void {
    this.editForm = this.fb.group({
      invoiceType: ['', Validators.required],
      contact: ['', Validators.required],
      lineAmountType: ['EXCLUSIVE', Validators.required],
      date: [new Date(), Validators.required],
      dueDate: [new Date(), Validators.required],
      status: ['DRAFT', Validators.required],
      reference: [''],
      note: ['', Validators.maxLength(2000)],
    });

    this.editForm.get('lineAmountType')?.valueChanges.subscribe(() => {
      this.recalculateTotals();
    });

    this.editForm.get('date')?.valueChanges.subscribe((issueDateVal) => {
      if (!this.canEditDueDate) {
        return;
      }
      this.validateDates();
      const dueDateVal = this.editForm.get('dueDate')?.value;
      if (issueDateVal && dueDateVal) {
        const dIssue = new Date(issueDateVal);
        const dDue = new Date(dueDateVal);
        dIssue.setHours(0, 0, 0, 0);
        dDue.setHours(0, 0, 0, 0);
        if (dDue.getTime() < dIssue.getTime()) {
          const newDue = new Date(dIssue.getTime() + 30 * 24 * 60 * 60 * 1000);
          this.editForm.get('dueDate')?.setValue(newDue, { emitEvent: false });
        }
      }
    });

    this.editForm.get('dueDate')?.valueChanges.subscribe(() => {
      this.validateDates();
    });
  }

  validateDates(): void {
    const dateCtrl = this.editForm.get('date');
    const dueDateCtrl = this.editForm.get('dueDate');
    if (!dateCtrl || !dueDateCtrl) return;

    const issueVal = dateCtrl.value;
    const dueVal = dueDateCtrl.value;
    if (issueVal && dueVal) {
      const dIssue = new Date(issueVal);
      const dDue = new Date(dueVal);
      dIssue.setHours(0, 0, 0, 0);
      dDue.setHours(0, 0, 0, 0);
      if (dDue.getTime() < dIssue.getTime()) {
        dueDateCtrl.setErrors({ ...dueDateCtrl.errors, dueDateBeforeIssueDate: true });
      } else {
        if (dueDateCtrl.hasError('dueDateBeforeIssueDate')) {
          const errors = { ...dueDateCtrl.errors };
          delete errors['dueDateBeforeIssueDate'];
          dueDateCtrl.setErrors(Object.keys(errors).length ? errors : null);
        }
      }
    }
  }

  get minDueDate(): Date {
    const issueVal = this.editForm.get('date')?.value;
    if (issueVal) {
      const d = new Date(issueVal);
      if (!isNaN(d.getTime())) {
        d.setHours(0, 0, 0, 0);
        return d;
      }
    }
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    return today;
  }

  loadInvoice(id: string): void {
    this.isLoading = true;
    this.loadError = null;

    this.invoiceService.getInvoiceById(id).subscribe({
      next: (res) => {
        this.isLoading = false;
        if (res.success && res.data) {
          this.invoice = res.data;
          this.populateFormWithInvoice(this.invoice);
        } else {
          this.loadError = 'Invoice details could not be found.';
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoading = false;
        this.loadError = err.error?.message || 'Failed to retrieve invoice details.';
        this.cdr.markForCheck();
      },
    });
  }

  loadContacts(): void {
    this.contactService.getAllContacts().subscribe({
      next: (res) => {
        if (res.success && 'data' in res && Array.isArray(res.data)) {
          this.contacts = res.data.map((c: any) => {
            const isCust = !!c.isCustomer;
            const isSupp = !!c.isSupplier;
            const typeInitials: 'CT' | 'SP' | 'BT' | '' =
              isCust && isSupp ? 'BT' : isCust ? 'CT' : isSupp ? 'SP' : '';
            return {
              id: c.contactId,
              name: c.contactName,
              isCustomer: isCust,
              isSupplier: isSupp,
              typeInitials,
              displayName: typeInitials ? `${c.contactName} (${typeInitials})` : c.contactName,
              paymentTerms: c.paymentTerms || null,
            };
          });
        }
      },
      error: (err) => console.error('Failed to load contacts:', err),
    });
  }

  loadMetadata(): void {
    this.invoiceService.getInvoiceMetadata().subscribe({
      next: (res) => {
        if (res.success && res.data) {
          if (res.data.invoiceTypes) {
            this.invoiceTypes = res.data.invoiceTypes.map((t) => ({
              id: t.id,
              name: t.name,
            }));
          }
        }
      },
      error: (err) => console.error('Failed to load invoice metadata:', err),
    });
  }

  private populateFormWithInvoice(inv: InvoiceDetailResponse): void {
    this.editForm.patchValue({
      invoiceType: this.invoiceTypes.find((t) => t.name.toUpperCase().includes(inv.type))?.id || '',
      contact: inv.contactId || '',
      lineAmountType: inv.lineAmountTypes || 'EXCLUSIVE',
      date: inv.date ? new Date(inv.date) : new Date(),
      dueDate: inv.dueDate ? new Date(inv.dueDate) : new Date(),
      status: inv.status || 'DRAFT',
      reference: inv.reference || '',
      note: inv.note || '',
    });

    const dueDateCtrl = this.editForm.get('dueDate');
    if (dueDateCtrl) {
      if (this.canEditDueDate) {
        dueDateCtrl.enable({ emitEvent: false });
      } else {
        dueDateCtrl.disable({ emitEvent: false });
      }
    }

    this.editableLineItems = (inv.lineItems || []).map((li: InvoiceLineItemDetail) => ({
      id: li.lineItemId || undefined,
      lineItemId: li.lineItemId || null,
      itemCode: li.itemCode || null,
      itemName: li.itemName || li.description || '',
      isLegacyUnlocked: !li.lineItemId,
      description: li.description || '',
      quantity: Number(li.quantity) || 1,
      unitAmount: Number(li.unitAmount) || 0,
      accountCode: li.accountCode || '400',
      discountRate: Number(li.discountRate) || 0,
      taxRate: 15,
      lineAmount: Number(li.lineAmount) || 0,
      taxAmount: Number(li.taxAmount) || 0,
      total: Number(li.total) || 0,
    }));

    this.ensureSavedSnapshotCatalogOptions();

    if (this.editableLineItems.length === 0) {
      this.addLineItem();
    }

    this.recalculateTotals();
  }

  startEditing(): void {
    if (!this.invoice || !this.canEdit) return;
    this.populateFormWithInvoice(this.invoice);
    this.isEditing = true;
  }

  cancelEditing(): void {
    if (this.invoice) {
      this.populateFormWithInvoice(this.invoice);
    }
    this.isEditing = false;
  }

  addLineItem(): void {
    this.editableLineItems = [
      ...this.editableLineItems,
      {
        lineItemId: null,
        itemCode: null,
        itemName: '',
        isLegacyUnlocked: false,
        description: '',
        quantity: 1,
        unitAmount: 0,
        accountCode: '400',
        discountRate: 0,
        taxRate: 15,
        lineAmount: 0,
        taxAmount: 0,
        total: 0,
      },
    ];
    this.recalculateTotals();
  }

  isEditingCell(rowIndex: number, column: DetailCellColumn): boolean {
    return this.activeCell?.rowIndex === rowIndex && this.activeCell?.column === column;
  }

  activateCell(rowIndex: number, column: DetailCellColumn, event?: Event): void {
    event?.stopPropagation();
    this.activeCell = { rowIndex, column };
    this.cdr.detectChanges();
    setTimeout(() => {
      if (column === 'item' || column === 'account') {
        this.activeSelect?.show(true);
      } else {
        const el = this.activeInput?.nativeElement;
        if (el) {
          el.focus();
          el.select();
        }
      }
    }, 0);
  }

  closeActiveCell(rowIndex?: number, column?: DetailCellColumn): void {
    if (
      rowIndex === undefined ||
      (this.activeCell?.rowIndex === rowIndex && (!column || this.activeCell?.column === column))
    ) {
      this.activeCell = null;
      this.cdr.markForCheck();
    }
  }

  getAccountOptionLabel(code: string): string {
    const found = this.accountOptions.find((a) => a.value === code);
    return found ? found.label : code || '';
  }

  goToLineItemSettings(event?: Event): void {
    if (event) {
      event.preventDefault();
      event.stopPropagation();
    }
    this.activeCell = null;
    this.router.navigate(['/main/invoice/line-items']);
  }

  onCatalogItemSelect(row: EditableLineItem, selectedId: string | null): void {
    if (!selectedId) {
      row.lineItemId = null;
      row.itemCode = null;
      row.itemName = '';
      row.isLegacyUnlocked = false;
      row.description = '';
      row.quantity = 1;
      row.unitAmount = 0;
      this.activeCell = null;
      this.recalculateTotals();
      this.cdr.markForCheck();
      return;
    }

    const chosen = this.catalogLineItems.find((c) => c.id === selectedId);
    if (!chosen) {
      return;
    }

    row.lineItemId = chosen.id;
    row.itemCode = chosen.itemCode || null;
    row.itemName = chosen.name;
    row.description = chosen.description;
    row.quantity = Math.max(1, Number(chosen.quantity) || 1);
    row.unitAmount = Math.max(0, Number(chosen.unitAmount) || 0);
    if (chosen.accountCode) {
      if (!this.accountOptions.some((a) => a.value === chosen.accountCode)) {
        this.accountOptions = [
          ...this.accountOptions,
          {
            label: chosen.accountName
              ? `${chosen.accountName} (${chosen.accountCode})`
              : chosen.accountCode,
            value: chosen.accountCode,
          },
        ];
      }
      row.accountCode = chosen.accountCode;
    }
    this.activeCell = null;
    this.recalculateTotals();
    this.cdr.markForCheck();
  }

  deleteLineItem(index: number): void {
    if (this.editableLineItems.length <= 1) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Warning',
        detail: 'An invoice must have at least one line item.',
        life: 3000,
      });
      return;
    }
    this.editableLineItems = this.editableLineItems.filter((_, i) => i !== index);
    this.recalculateTotals();
  }

  onItemChange(item: EditableLineItem): void {
    this.recalculateTotals();
  }

  recalculateTotals(): void {
    const amountType = this.editForm?.get('lineAmountType')?.value || 'EXCLUSIVE';
    let runningSubTotal = 0;
    let runningTaxTotal = 0;

    this.editableLineItems.forEach((item) => {
      const q = Math.max(1, Number(item.quantity) || 1);
      const p = Number(item.unitAmount) || 0;
      const d = Number(item.discountRate) || 0;
      const net = d > 0 ? q * p * ((100 - d) / 100) : q * p;
      item.lineAmount = net;

      let tax = 0;
      let total = net;
      if (amountType === 'EXCLUSIVE') {
        tax = net * ((item.taxRate || 15) / 100);
        total = net + tax;
      } else if (amountType === 'INCLUSIVE') {
        const factor = (item.taxRate || 15) / (100 + (item.taxRate || 15));
        tax = net * factor;
        total = net;
      } else {
        tax = 0;
        total = net;
      }

      item.taxAmount = tax;
      item.total = total;
      runningSubTotal += net;
      runningTaxTotal += tax;
    });

    this.editSubTotal = runningSubTotal;
    this.editTotalTax = runningTaxTotal;
    this.editGrandTotal = runningSubTotal + (amountType === 'NO_TAX' ? 0 : runningTaxTotal);
  }

  saveInvoice(): void {
    if (this.editForm.invalid) {
      this.editForm.markAllAsTouched();
      this.messageService.add({
        severity: 'error',
        summary: 'Validation Error',
        detail: 'Please fill in all required fields.',
        life: 3000,
      });
      return;
    }

    if (this.editableLineItems.some((item) => !item.lineItemId && !item.isLegacyUnlocked)) {
      this.messageService.add({
        severity: 'error',
        summary: 'Line Item Required',
        detail: 'Please select a predefined item from the Item dropdown for every invoice row.',
        life: 3500,
      });
      return;
    }

    if (!this.invoiceId || !this.invoice) return;

    const formatDate = (d: any): string => {
      if (!d) return '';
      const dateObj = d instanceof Date ? d : new Date(d);
      if (isNaN(dateObj.getTime())) return '';
      const year = dateObj.getFullYear();
      const month = String(dateObj.getMonth() + 1).padStart(2, '0');
      const day = String(dateObj.getDate()).padStart(2, '0');
      return `${year}-${month}-${day}`;
    };

    const payload = {
      invoiceType: this.editForm.get('invoiceType')?.value || this.invoiceTypes[0]?.id,
      contact: this.editForm.get('contact')?.value || this.invoice.contactId,
      lineAmountType: this.editForm.get('lineAmountType')?.value || 'EXCLUSIVE',
      date: formatDate(this.editForm.get('date')?.value),
      dueDate: this.canEditDueDate ? formatDate(this.editForm.get('dueDate')?.value) : null,
      status: this.editForm.get('status')?.value || 'DRAFT',
      taxEligible: true,
      reference: this.editForm.get('reference')?.value?.trim() || '',
      note: this.editForm.get('note')?.value?.trim() || null,
      invoiceNumber: this.invoice.invoiceNumber,
      lineItems: this.editableLineItems.map((item) => ({
        lineItemId: item.lineItemId || null,
        description: (item.description || item.itemName || 'Invoice Item').trim(),
        quantity: Math.max(1, Number(item.quantity) || 1),
        unitAmount: Number(item.unitAmount) || 0,
        accountCode: item.accountCode || '400',
        overrideTaxType: null,
        discountRate: Number(item.discountRate) || 0,
      })),
    };

    this.isSaving = true;
    this.invoiceService.updateInvoice(this.invoiceId, payload).subscribe({
      next: (res) => {
        this.isSaving = false;
        this.isEditing = false;
        if (res.success && res.data) {
          this.invoice = res.data;
        }
        if (this.invoiceId) {
          this.loadInvoiceJournals(this.invoiceId);
        }
        this.messageService.add({
          severity: 'success',
          summary: 'Invoice Updated',
          detail: 'Invoice changes have been saved successfully.',
          life: 3000,
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isSaving = false;
        const msg = err.error?.message || err.message || 'Failed to update invoice.';
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: msg,
          life: 4000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  // Quick Status Actions
  openChangeStatusDialog(): void {
    if (!this.invoice || !this.canChangeStatus) return;
    this.selectedNewStatus = this.allowedNextStatusOptions[0]?.value || '';
    this.showStatusDialog = true;
  }

  applyStatusChange(newStatus?: string): void {
    const statusToApply = newStatus || this.selectedNewStatus;
    if (!this.invoiceId || !statusToApply) return;

    this.isUpdatingStatus = true;
    this.invoiceService.updateInvoiceStatus(this.invoiceId, statusToApply).subscribe({
      next: (res) => {
        this.isUpdatingStatus = false;
        this.showStatusDialog = false;
        if (this.invoice) {
          this.invoice = {
            ...this.invoice,
            status: statusToApply,
          };
        }
        if (this.invoiceId) {
          this.loadInvoiceJournals(this.invoiceId);
        }
        this.messageService.add({
          severity: 'success',
          summary: 'Status Updated',
          detail: `Invoice status changed to ${statusToApply}.`,
          life: 3000,
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isUpdatingStatus = false;
        const msg = err.error?.message || err.message || 'Failed to change invoice status.';
        this.messageService.add({
          severity: 'error',
          summary: 'Status Update Failed',
          detail: msg,
          life: 4000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  // Delete Action
  confirmDelete(): void {
    if (!this.canDelete) return;
    this.showDeleteDialog = true;
  }

  executeDelete(): void {
    if (!this.invoiceId) return;
    this.isDeleting = true;
    this.invoiceService.deleteInvoice(this.invoiceId).subscribe({
      next: () => {
        this.isDeleting = false;
        this.showDeleteDialog = false;
        this.messageService.add({
          severity: 'success',
          summary: 'Invoice Deleted',
          detail: 'The invoice has been successfully deleted.',
          life: 3000,
        });
        setTimeout(() => {
          this.router.navigate(['/main/invoice']);
        }, 600);
      },
      error: (err) => {
        this.isDeleting = false;
        const msg = err.error?.message || err.message || 'Failed to delete invoice.';
        this.messageService.add({
          severity: 'error',
          summary: 'Delete Failed',
          detail: msg,
          life: 4000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  // Navigation
  goToPreview(): void {
    if (!this.invoiceId) return;
    this.router.navigate(['/main/invoice/preview', this.invoiceId]);
  }

  goBack(): void {
    this.router.navigate(['/main/invoice']);
  }

  getTypeTagSeverity(type?: string): 'success' | 'warn' {
    return type?.toUpperCase().includes('CUSTOMER') ? 'success' : 'warn';
  }

  getStatusSeverity(status?: string): 'secondary' | 'info' | 'success' | 'warn' | 'danger' | 'contrast' {
    switch (status?.toUpperCase()) {
      case 'DRAFT':
        return 'secondary';
      case 'SUBMITTED':
        return 'warn';
      case 'APPROVED':
      case 'AUTHORISED':
        return 'info';
      case 'PAID':
        return 'success';
      case 'VOIDED':
        return 'danger';
      default:
        return 'secondary';
    }
  }
}
