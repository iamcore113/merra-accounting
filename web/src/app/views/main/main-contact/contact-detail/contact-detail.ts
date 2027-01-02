import { Component, OnInit, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { FormBuilder, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { TooltipModule } from 'primeng/tooltip';
import { InputTextModule } from 'primeng/inputtext';
import { CheckboxModule } from 'primeng/checkbox';
import { SelectModule } from 'primeng/select';
import { DrawerModule } from 'primeng/drawer';
import { MessageService } from 'primeng/api';

import { ContactService } from '../../../../shared/services/contact-service';
import { InvoiceReminderService } from '../../../../shared/services/invoice-reminder-service';
import { LocalStorageService } from '../../../../shared/services/local-storage-service';
import { NetworkKeyService } from '../../../../shared/services/network-key-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { ContactDeleteCheckResponse, ContactDetailResponse, UpdateContactRequest } from '../../../../shared/models/contacts';
import { PaymentTermRule, PaymentTerms, PaymentTermTypes } from '../../../../shared/models/organization';
import { ResolveNetworkKeyResponse } from '../../../../shared/models/network-key';
import { Config, SuccessResponse } from '../../../../shared/models/api_response';
import { PaymentTermsReminder } from '../../../../shared/components/payment-terms-reminder/payment-terms-reminder';
import {
  PAYMENT_TERM_TYPE_OPTIONS,
  calculateDueDateFromTerm,
  formatPaymentTermSummary,
  formatPreviewDate,
  getDayBoundsForType,
  getPaymentTermTypeOption,
  isTermConfigured,
  validatePaymentTermRule,
} from '../../../../shared/utils/payment-terms.util';

@Component({
  selector: 'app-contact-detail',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    FormsModule,
    ReactiveFormsModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    TooltipModule,
    InputTextModule,
    CheckboxModule,
    SelectModule,
    DrawerModule,
    PaymentTermsReminder,
  ],
  templateUrl: './contact-detail.html',
  styleUrl: './contact-detail.scss',
})
export class ContactDetail implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  private readonly contactService = inject(ContactService);
  private readonly invoiceReminderService = inject(InvoiceReminderService);
  private readonly localStorage = inject(LocalStorageService);
  private readonly networkKeyService = inject(NetworkKeyService);
  private readonly organizationService = inject(OrganizationService);
  private readonly messageService = inject(MessageService);
  private readonly cdr = inject(ChangeDetectorRef);

  contactId: string | null = null;
  contact: ContactDetailResponse | null = null;
  isLoading = true;
  loadError: string | null = null;

  // Edit Mode state
  isEditing = false;
  isSaving = false;
  editForm!: FormGroup;
  isCheckingAccountNumber = false;
  accountNumberExistsError: string | null = null;
  initialAccountNumber: string | null = null;

  // Merra Network Subscription state
  isResolvingKey = false;
  resolvedCounterparty: ResolveNetworkKeyResponse | null = null;
  resolveKeyError: string | null = null;

  // Delete state
  showDeleteDialog = false;
  isCheckingDelete = false;
  deleteCheck: ContactDeleteCheckResponse | null = null;
  deleteCheckError: string | null = null;
  isDeleting = false;
  canManageInvoiceReminders = false;

  // Payment Terms state (Contact-level overrides + Organization defaults for reference)
  readonly paymentTermTypeOptions = PAYMENT_TERM_TYPE_OPTIONS;
  orgPaymentTerms: PaymentTerms | null = null;
  salesTermType: PaymentTermTypes | null = null;
  salesTermDay: number | null = null;
  billsTermType: PaymentTermTypes | null = null;
  billsTermDay: number | null = null;

  readonly statusOptions = [
    { label: 'Active', value: 'ACTIVE' },
    { label: 'Archived', value: 'ARCHIVED' },
  ];

  ngOnInit(): void {
    this.initForm();
    this.contactId = this.route.snapshot.paramMap.get('id');
    if (!this.contactId) {
      this.loadError = 'Invalid contact identifier.';
      this.isLoading = false;
      return;
    }
    this.loadContactDetails(this.contactId);
    if (this.localStorage.getItem('access_token')) {
      this.invoiceReminderService.getSettings().subscribe({
        next: (res) => {
          this.canManageInvoiceReminders = !!res?.success;
          this.cdr.markForCheck();
        },
        error: () => {
          this.canManageInvoiceReminders = false;
          this.cdr.markForCheck();
        },
      });
      this.organizationService.getPaymentTerms().subscribe({
        next: (res: Config) => {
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
  }

  private initForm(): void {
    this.editForm = this.fb.group({
      name: ['', [Validators.required, Validators.minLength(2)]],
      accountNumberSuffix: ['', [Validators.pattern(/^\d{4}$/)]],
      isSupplier: [false],
      isCustomer: [true],
      firstName: [''],
      lastName: [''],
      emailAddress: ['', [Validators.email]],
      ccEmail: ['', [Validators.email]],
      taxNumber: [''],
      companyNumber: [''],
      contactStatus: ['ACTIVE'],
      isTenant: [false],
      counterpartyKey: [''],
      excludeFromInvoiceReminders: [false],
    });

    this.editForm.get('isCustomer')?.valueChanges.subscribe(() => {
      this.validateAccountNumberDuplication();
    });

    this.editForm.get('isSupplier')?.valueChanges.subscribe(() => {
      this.validateAccountNumberDuplication();
    });
  }

  loadContactDetails(id: string): void {
    this.isLoading = true;
    this.loadError = null;

    this.contactService.getContactById(id).subscribe({
      next: (res: SuccessResponse<ContactDetailResponse>) => {
        this.isLoading = false;
        if (res.success && res.data) {
          this.contact = res.data;
          this.populateForm(res.data);
        } else {
          this.loadError = res.message || 'Unable to load contact details.';
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoading = false;
        this.loadError = err.error?.message || err.message || 'Contact not found or error loading details.';
        this.cdr.markForCheck();
      },
    });
  }

  private populateForm(c: ContactDetailResponse): void {
    this.initialAccountNumber = c.accountNumber || null;
    let suffix = '';
    if (c.accountNumber) {
      const parts = c.accountNumber.split('-');
      suffix = parts.length > 1 ? parts[1] : c.accountNumber;
    }

    this.editForm.patchValue({
      name: c.name,
      accountNumberSuffix: suffix,
      isSupplier: !!c.isSupplier,
      isCustomer: !!c.isCustomer,
      firstName: c.firstName || '',
      lastName: c.lastName || '',
      emailAddress: c.emailAddress || '',
      ccEmail: c.ccEmail || '',
      taxNumber: c.taxNumber || '',
      companyNumber: c.companyNumber || '',
      contactStatus: c.contactStatus || 'ACTIVE',
      isTenant: !!c.isTenant,
      counterpartyKey: c.counterpartyKey || '',
      excludeFromInvoiceReminders: !!c.excludeFromInvoiceReminders,
    });

    if (c.counterPartyName || c.counterPartyId) {
      this.resolvedCounterparty = {
        isValid: true,
        organizationId: c.counterPartyId || undefined,
        organizationName: c.counterPartyName || undefined,
      };
    } else {
      this.resolvedCounterparty = null;
    }

    this.salesTermType = c.paymentTerms?.sales?.type ?? null;
    this.salesTermDay = c.paymentTerms?.sales?.day ?? null;
    this.billsTermType = c.paymentTerms?.bills?.type ?? null;
    this.billsTermDay = c.paymentTerms?.bills?.day ?? null;
  }

  private normalizeNullableNumber(value: number | string | null | undefined): number | null {
    if (value === null || value === undefined || String(value).trim() === '') {
      return null;
    }
    const parsed = Number(value);
    return Number.isNaN(parsed) ? null : parsed;
  }

  private buildTermRule(day: number | null, type: PaymentTermTypes | null): PaymentTermRule | null {
    const normalized = this.normalizeNullableNumber(day);
    if (!type || normalized === null) {
      return null;
    }
    return { day: Math.trunc(normalized), type };
  }

  get salesDayBounds(): { min: number; max: number } {
    return getDayBoundsForType(this.salesTermType);
  }

  get billsDayBounds(): { min: number; max: number } {
    return getDayBoundsForType(this.billsTermType);
  }

  get salesDayLabel(): string {
    return getPaymentTermTypeOption(this.salesTermType)?.dayLabel || 'Day / Days';
  }

  get billsDayLabel(): string {
    return getPaymentTermTypeOption(this.billsTermType)?.dayLabel || 'Day / Days';
  }

  get salesDayPlaceholder(): string {
    return getPaymentTermTypeOption(this.salesTermType)?.dayPlaceholder || 'e.g. 20';
  }

  get billsDayPlaceholder(): string {
    return getPaymentTermTypeOption(this.billsTermType)?.dayPlaceholder || 'e.g. 14';
  }

  get salesPaymentTermError(): string | null {
    if (!this.editForm?.get('isCustomer')?.value) return null;
    return validatePaymentTermRule(this.salesTermDay, this.salesTermType, 'Sales');
  }

  get billsPaymentTermError(): string | null {
    if (!this.editForm?.get('isSupplier')?.value) return null;
    return validatePaymentTermRule(this.billsTermDay, this.billsTermType, 'Bills');
  }

  get hasCustomSalesTerms(): boolean {
    return isTermConfigured(this.contact?.paymentTerms?.sales);
  }

  get hasCustomBillsTerms(): boolean {
    return isTermConfigured(this.contact?.paymentTerms?.bills);
  }

  get effectiveSalesTermsLabel(): string {
    if (this.hasCustomSalesTerms) {
      return formatPaymentTermSummary(this.contact?.paymentTerms?.sales, 'sales');
    }
    return formatPaymentTermSummary(this.orgPaymentTerms?.sales, 'sales');
  }

  get effectiveBillsTermsLabel(): string {
    if (this.hasCustomBillsTerms) {
      return formatPaymentTermSummary(this.contact?.paymentTerms?.bills, 'bills');
    }
    return formatPaymentTermSummary(this.orgPaymentTerms?.bills, 'bills');
  }

  get orgSalesDefaultSummary(): string {
    return formatPaymentTermSummary(this.orgPaymentTerms?.sales, 'sales');
  }

  get orgBillsDefaultSummary(): string {
    return formatPaymentTermSummary(this.orgPaymentTerms?.bills, 'bills');
  }

  get salesTermPreview(): string {
    const rule = this.buildTermRule(this.salesTermDay, this.salesTermType);
    if (!rule || this.salesPaymentTermError) return '';
    const due = formatPreviewDate(calculateDueDateFromTerm(new Date(), rule));
    return `${formatPaymentTermSummary(rule, 'sales')} (invoice today → due ${due})`;
  }

  get billsTermPreview(): string {
    const rule = this.buildTermRule(this.billsTermDay, this.billsTermType);
    if (!rule || this.billsPaymentTermError) return '';
    const due = formatPreviewDate(calculateDueDateFromTerm(new Date(), rule));
    return `${formatPaymentTermSummary(rule, 'bills')} (bill today → due ${due})`;
  }

  onSalesTermTypeChange(nextType: PaymentTermTypes | null): void {
    this.salesTermType = nextType;
    if (!nextType) {
      this.salesTermDay = null;
      return;
    }
    const bounds = getDayBoundsForType(nextType);
    const current = this.normalizeNullableNumber(this.salesTermDay);
    if (current === null) {
      this.salesTermDay = bounds.min === 1 ? 20 : 30;
    } else if (current < bounds.min || current > bounds.max) {
      this.salesTermDay = Math.min(Math.max(current, bounds.min), bounds.max);
    }
  }

  onBillsTermTypeChange(nextType: PaymentTermTypes | null): void {
    this.billsTermType = nextType;
    if (!nextType) {
      this.billsTermDay = null;
      return;
    }
    const bounds = getDayBoundsForType(nextType);
    const current = this.normalizeNullableNumber(this.billsTermDay);
    if (current === null) {
      this.billsTermDay = bounds.min === 1 ? 15 : 30;
    } else if (current < bounds.min || current > bounds.max) {
      this.billsTermDay = Math.min(Math.max(current, bounds.min), bounds.max);
    }
  }

  clearSalesPaymentTerm(): void {
    this.salesTermType = null;
    this.salesTermDay = null;
  }

  clearBillsPaymentTerm(): void {
    this.billsTermType = null;
    this.billsTermDay = null;
  }

  get currentPrefix(): 'CUST' | 'SUP' | 'BOTH' {
    const isCustomer = !!this.editForm?.get('isCustomer')?.value;
    const isSupplier = !!this.editForm?.get('isSupplier')?.value;
    if (isCustomer && isSupplier) {
      return 'BOTH';
    }
    if (isSupplier) {
      return 'SUP';
    }
    return 'CUST';
  }

  onAccountSuffixInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    const sanitized = input.value.replace(/\D/g, '').slice(0, 4);
    this.editForm.get('accountNumberSuffix')?.setValue(sanitized, { emitEvent: false });
    this.accountNumberExistsError = null;
    this.validateAccountNumberDuplication();
  }

  validateAccountNumberDuplication(): void {
    const suffix = this.editForm.get('accountNumberSuffix')?.value?.trim();
    if (!suffix || suffix.length !== 4) {
      this.accountNumberExistsError = null;
      return;
    }

    const fullAccNum = `${this.currentPrefix}-${suffix}`;
    // If it matches the contact's existing account number, no duplicate error
    if (this.initialAccountNumber && fullAccNum.toUpperCase() === this.initialAccountNumber.toUpperCase()) {
      this.accountNumberExistsError = null;
      const errors = { ...this.editForm.get('accountNumberSuffix')?.errors };
      delete errors['alreadyExists'];
      this.editForm.get('accountNumberSuffix')?.setErrors(Object.keys(errors).length ? errors : null);
      this.cdr.markForCheck();
      return;
    }

    this.isCheckingAccountNumber = true;
    this.contactService.checkAccountNumberExists(fullAccNum).subscribe({
      next: (res) => {
        this.isCheckingAccountNumber = false;
        if (res.success && res.data) {
          if (res.data.exists) {
            this.accountNumberExistsError = `Account number ${fullAccNum} already exists for this organization.`;
            this.editForm.get('accountNumberSuffix')?.setErrors({
              ...this.editForm.get('accountNumberSuffix')?.errors,
              alreadyExists: true,
            });
            this.editForm.get('accountNumberSuffix')?.markAsTouched();
          } else {
            this.accountNumberExistsError = null;
            const errors = { ...this.editForm.get('accountNumberSuffix')?.errors };
            delete errors['alreadyExists'];
            this.editForm.get('accountNumberSuffix')?.setErrors(Object.keys(errors).length ? errors : null);
          }
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.isCheckingAccountNumber = false;
        this.cdr.markForCheck();
      },
    });
  }

  startEditing(): void {
    if (this.contact) {
      this.populateForm(this.contact);
    }
    this.isEditing = true;
    this.accountNumberExistsError = null;
  }

  cancelEditing(): void {
    if (this.contact) {
      this.populateForm(this.contact);
    }
    this.isEditing = false;
    this.accountNumberExistsError = null;
  }

  onToggleTenant(checked: boolean): void {
    if (!checked) {
      this.editForm.get('counterpartyKey')?.setValue('');
      this.resolvedCounterparty = null;
      this.resolveKeyError = null;
    }
  }

  onCounterpartyKeyInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    const key = input.value.trim();
    this.resolveKeyError = null;
    this.resolvedCounterparty = null;

    if (key.length >= 10 && key.startsWith('mrk_live_')) {
      this.verifyNetworkKey();
    }
  }

  verifyNetworkKey(): void {
    const key = this.editForm.get('counterpartyKey')?.value?.trim();
    if (!key) {
      this.resolveKeyError = 'Please enter a Merra Network Key to verify';
      this.resolvedCounterparty = null;
      return;
    }

    this.isResolvingKey = true;
    this.resolveKeyError = null;
    this.networkKeyService.resolveNetworkKey(key).subscribe({
      next: (res) => {
        this.isResolvingKey = false;
        if (res.success && res.data && res.data.isValid) {
          this.resolvedCounterparty = res.data;
          this.resolveKeyError = null;
          const currentName = this.editForm.get('name')?.value?.trim();
          const legalName = res.data.legalName || res.data.organizationName;
          if (!currentName && legalName) {
            this.editForm.get('name')?.setValue(legalName);
          }
        } else {
          this.resolvedCounterparty = null;
          this.resolveKeyError = res.data?.message || res.message || 'Invalid or inactive Merra Network Key';
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isResolvingKey = false;
        this.resolvedCounterparty = null;
        this.resolveKeyError = err.error?.message || err.message || 'Failed to verify Merra Network Key';
        this.cdr.markForCheck();
      },
    });
  }

  applyResolvedName(): void {
    const legalName = this.resolvedCounterparty?.legalName || this.resolvedCounterparty?.organizationName;
    if (legalName) {
      this.editForm.get('name')?.setValue(legalName);
      this.messageService.add({
        severity: 'info',
        summary: 'Name Updated',
        detail: `Contact name updated to legal name '${legalName}'`,
        life: 2000,
      });
    }
  }

  copyCounterpartyKey(key: string): void {
    if (navigator?.clipboard?.writeText) {
      navigator.clipboard.writeText(key).then(() => {
        this.messageService.add({
          severity: 'info',
          summary: 'Copied',
          detail: 'Counterparty Key copied to clipboard',
          life: 2000,
        });
      });
    }
  }

  saveChanges(): void {
    if (this.editForm.invalid) {
      this.editForm.markAllAsTouched();
      return;
    }

    const isCustomer = !!this.editForm.get('isCustomer')?.value;
    const isSupplier = !!this.editForm.get('isSupplier')?.value;
    if (!isCustomer && !isSupplier) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Relationship Required',
        detail: 'Please select at least one relationship type (Customer, Supplier, or Both).',
      });
      return;
    }

    const isTenant = !!this.editForm.get('isTenant')?.value;
    const counterpartyKey = this.editForm.get('counterpartyKey')?.value?.trim() || null;

    if (isTenant && !counterpartyKey) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Network Key Required',
        detail: 'Please enter a Counterparty Network Key to connect as a Merra Organization.',
      });
      return;
    }

    if (!this.contactId) return;

    const paymentTermErr = this.salesPaymentTermError || this.billsPaymentTermError;
    if (paymentTermErr) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Invalid Payment Terms',
        detail: paymentTermErr,
      });
      return;
    }

    const salesRule = isCustomer ? this.buildTermRule(this.salesTermDay, this.salesTermType) : null;
    const billsRule = isSupplier ? this.buildTermRule(this.billsTermDay, this.billsTermType) : null;
    const paymentTerms: PaymentTerms | null =
      salesRule || billsRule ? { sales: salesRule, bills: billsRule } : null;

    this.isSaving = true;
    const formValue = { ...this.editForm.value };
    const suffix = formValue.accountNumberSuffix?.trim();
    const payload: UpdateContactRequest = {
      name: formValue.name,
      firstName: formValue.firstName || null,
      lastName: formValue.lastName || null,
      emailAddress: formValue.emailAddress || null,
      ccEmail: formValue.ccEmail?.trim() || null,
      accountNumber: suffix ? `${this.currentPrefix}-${suffix}` : null,
      isSupplier,
      isCustomer,
      taxNumber: formValue.taxNumber || null,
      companyNumber: formValue.companyNumber || null,
      contactStatus: formValue.contactStatus || 'ACTIVE',
      isTenant,
      counterpartyKey,
      excludeFromInvoiceReminders: this.canManageInvoiceReminders
        ? (isCustomer ? !!formValue.excludeFromInvoiceReminders : false)
        : undefined,
      paymentTerms,
    };

    this.contactService.updateContact(this.contactId, payload).subscribe({
      next: (res: SuccessResponse<ContactDetailResponse>) => {
        this.isSaving = false;
        if (res.success && res.data) {
          this.contact = res.data;
          this.populateForm(res.data);
          this.isEditing = false;
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: res.message || 'Contact details updated successfully',
          });
        } else {
          this.messageService.add({
            severity: 'error',
            summary: 'Update Failed',
            detail: res.message || 'Failed to update contact',
          });
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isSaving = false;
        const msg = err.error?.message || err.message || 'Failed to update contact';
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: msg,
        });
        this.cdr.markForCheck();
      },
    });
  }

  // Delete methods
  openDeleteDialog(): void {
    this.showDeleteDialog = true;
    this.deleteCheck = null;
    this.deleteCheckError = null;

    if (!this.contactId) {
      return;
    }

    this.isCheckingDelete = true;
    this.contactService.checkContactDeletion(this.contactId).subscribe({
      next: (res) => {
        this.isCheckingDelete = false;
        if (res.success && res.data) {
          this.deleteCheck = res.data;
        } else {
          this.deleteCheckError = res.message || 'Could not verify whether this contact has linked financial records.';
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isCheckingDelete = false;
        this.deleteCheckError =
          err.error?.message || err.message || 'Could not verify whether this contact has linked financial records.';
        this.cdr.markForCheck();
      },
    });
  }

  closeDeleteDialog(): void {
    this.showDeleteDialog = false;
    this.isCheckingDelete = false;
    this.deleteCheck = null;
    this.deleteCheckError = null;
  }

  confirmDelete(): void {
    if (!this.contactId || this.isCheckingDelete || (this.deleteCheck && !this.deleteCheck.canDelete)) {
      return;
    }
    this.isDeleting = true;

    this.contactService.deleteContact(this.contactId).subscribe({
      next: (res: Config) => {
        this.isDeleting = false;
        this.showDeleteDialog = false;
        this.messageService.add({
          severity: 'success',
          summary: 'Deleted',
          detail: res.message || 'Contact deleted successfully',
        });
        this.router.navigate(['/main/contacts']);
      },
      error: (err) => {
        this.isDeleting = false;
        this.showDeleteDialog = false;
        const msg = err.error?.message || err.message || 'Failed to delete contact';
        this.messageService.add({
          severity: 'error',
          summary: 'Delete Failed',
          detail: msg,
        });
        this.cdr.markForCheck();
      },
    });
  }

  get relationshipLabel(): string {
    if (!this.contact) return '—';
    if (this.contact.isCustomer && this.contact.isSupplier) {
      return 'Customer & Supplier';
    }
    if (this.contact.isSupplier) {
      return 'Supplier';
    }
    if (this.contact.isCustomer) {
      return 'Customer';
    }
    return 'None';
  }

  get relationshipType(): 'BOTH' | 'CUSTOMER' | 'SUPPLIER' | 'NONE' {
    if (!this.contact) return 'NONE';
    if (this.contact.isCustomer && this.contact.isSupplier) return 'BOTH';
    if (this.contact.isSupplier) return 'SUPPLIER';
    if (this.contact.isCustomer) return 'CUSTOMER';
    return 'NONE';
  }

  get contactInitials(): string {
    if (!this.contact?.name) return '?';
    const parts = this.contact.name.trim().split(/\s+/);
    if (parts.length >= 2) {
      return `${parts[0][0]}${parts[1][0]}`.toUpperCase();
    }
    return this.contact.name.substring(0, 2).toUpperCase();
  }

  get personFullName(): string {
    if (!this.contact) return '—';
    const first = this.contact.firstName?.trim() || '';
    const last = this.contact.lastName?.trim() || '';
    const full = `${first} ${last}`.trim();
    return full || '—';
  }

  getStatusSeverity(status?: string): 'success' | 'secondary' | 'info' | 'warn' | 'danger' {
    switch (status?.toUpperCase()) {
      case 'ACTIVE':
        return 'success';
      case 'ARCHIVED':
        return 'secondary';
      default:
        return 'info';
    }
  }

  copyToClipboard(text?: string | null, label = 'Copied'): void {
    if (!text) return;
    navigator.clipboard.writeText(text).then(
      () => {
        this.messageService.add({
          severity: 'info',
          summary: 'Copied',
          detail: `${label} copied to clipboard`,
          life: 2000,
        });
      },
      () => {
        this.messageService.add({
          severity: 'warn',
          summary: 'Copy Failed',
          detail: 'Could not copy to clipboard',
          life: 2000,
        });
      }
    );
  }

  goBack(): void {
    this.router.navigate(['/main/contacts']);
  }
}
