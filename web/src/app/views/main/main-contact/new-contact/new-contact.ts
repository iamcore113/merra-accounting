import { Component, OnInit, ChangeDetectorRef, inject, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterModule } from '@angular/router';
import { FormBuilder, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { CheckboxModule } from 'primeng/checkbox';
import { SelectModule } from 'primeng/select';
import { TooltipModule } from 'primeng/tooltip';
import { MessageService } from 'primeng/api';
import { ContactService } from '../../../../shared/services/contact-service';
import { InvoiceReminderService } from '../../../../shared/services/invoice-reminder-service';
import { LocalStorageService } from '../../../../shared/services/local-storage-service';
import { NetworkKeyService } from '../../../../shared/services/network-key-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { ResolveNetworkKeyResponse } from '../../../../shared/models/network-key';
import { PaymentTermRule, PaymentTerms, PaymentTermTypes } from '../../../../shared/models/organization';
import {
  PAYMENT_TERM_TYPE_OPTIONS,
  calculateDueDateFromTerm,
  formatPaymentTermSummary,
  formatPreviewDate,
  getDayBoundsForType,
  getPaymentTermTypeOption,
  validatePaymentTermRule,
} from '../../../../shared/utils/payment-terms.util';
import { Config } from '../../../../shared/models/api_response';
import { PaymentTermsReminder } from '../../../../shared/components/payment-terms-reminder/payment-terms-reminder';

@Component({
  selector: 'app-new-contact',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    ReactiveFormsModule,
    FormsModule,
    ButtonModule,
    InputTextModule,
    CheckboxModule,
    SelectModule,
    TooltipModule,
    PaymentTermsReminder,
  ],
  templateUrl: './new-contact.html',
  styleUrl: './new-contact.scss',
})
export class NewContact implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly router = inject(Router);
  private readonly contactService = inject(ContactService);
  private readonly invoiceReminderService = inject(InvoiceReminderService);
  private readonly localStorage = inject(LocalStorageService);
  private readonly networkKeyService = inject(NetworkKeyService);
  private readonly organizationService = inject(OrganizationService);
  private readonly messageService = inject(MessageService);
  private readonly cdr = inject(ChangeDetectorRef);

  @Input() isSidebar = false;
  @Output() contactCreated = new EventEmitter<void>();
  @Output() cancelled = new EventEmitter<void>();

  contactForm!: FormGroup;
  isSubmitting = false;
  isCheckingAccountNumber = false;
  accountNumberExistsError: string | null = null;

  // Merra Network Subscription state
  isResolvingKey = false;
  resolvedCounterparty: ResolveNetworkKeyResponse | null = null;
  resolveKeyError: string | null = null;
  canManageInvoiceReminders = false;
  showAdvancedSettings = false;

  // Payment Terms state (Contact-level overrides)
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
    this.contactForm = this.fb.group({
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

    this.contactForm.get('isCustomer')?.valueChanges.subscribe(() => {
      this.validateAccountNumberDuplication();
    });

    this.contactForm.get('isSupplier')?.valueChanges.subscribe(() => {
      this.validateAccountNumberDuplication();
    });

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
    if (!this.contactForm?.get('isCustomer')?.value) return null;
    return validatePaymentTermRule(this.salesTermDay, this.salesTermType, 'Sales');
  }

  get billsPaymentTermError(): string | null {
    if (!this.contactForm?.get('isSupplier')?.value) return null;
    return validatePaymentTermRule(this.billsTermDay, this.billsTermType, 'Bills');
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
    const isCustomer = !!this.contactForm?.get('isCustomer')?.value;
    const isSupplier = !!this.contactForm?.get('isSupplier')?.value;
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
    let val = input.value.replace(/^(CUST|SUP|BOTH)-?/i, '').replace(/\D/g, '');
    if (val.length > 4) {
      val = val.slice(0, 4);
    }
    input.value = val;
    this.contactForm.get('accountNumberSuffix')?.setValue(val, { emitEvent: false });
    this.validateAccountNumberDuplication();
  }

  validateAccountNumberDuplication(): void {
    const suffix = this.contactForm.get('accountNumberSuffix')?.value?.trim();
    if (!suffix || suffix.length !== 4) {
      this.accountNumberExistsError = null;
      if (this.contactForm.get('accountNumberSuffix')?.hasError('alreadyExists')) {
        const errors = { ...this.contactForm.get('accountNumberSuffix')?.errors };
        delete errors['alreadyExists'];
        this.contactForm.get('accountNumberSuffix')?.setErrors(Object.keys(errors).length ? errors : null);
      }
      return;
    }

    const fullAccountNumber = `${this.currentPrefix}-${suffix}`;
    this.isCheckingAccountNumber = true;
    this.contactService.checkAccountNumberExists(fullAccountNumber).subscribe({
      next: (res) => {
        this.isCheckingAccountNumber = false;
        if (res.data?.exists) {
          this.accountNumberExistsError = `Account number '${fullAccountNumber}' already exists for this organization`;
          this.contactForm.get('accountNumberSuffix')?.setErrors({
            ...this.contactForm.get('accountNumberSuffix')?.errors,
            alreadyExists: true,
          });
        } else {
          this.accountNumberExistsError = null;
          if (this.contactForm.get('accountNumberSuffix')?.hasError('alreadyExists')) {
            const errors = { ...this.contactForm.get('accountNumberSuffix')?.errors };
            delete errors['alreadyExists'];
            this.contactForm.get('accountNumberSuffix')?.setErrors(Object.keys(errors).length ? errors : null);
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

  onToggleTenant(checked: boolean): void {
    if (!checked) {
      this.contactForm.get('counterpartyKey')?.setValue('');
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
    const key = this.contactForm.get('counterpartyKey')?.value?.trim();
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

          // If contact name is empty or default, suggest the resolved organization's legal name
          const currentName = this.contactForm.get('name')?.value?.trim();
          const legalName = res.data.legalName || res.data.organizationName;
          if (!currentName && legalName) {
            this.contactForm.get('name')?.setValue(legalName);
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
      this.contactForm.get('name')?.setValue(legalName);
      this.messageService.add({
        severity: 'info',
        summary: 'Name Updated',
        detail: `Contact name updated to legal name '${legalName}'`,
        life: 2000,
      });
    }
  }

  onSubmit(): void {
    if (this.contactForm.invalid) {
      this.contactForm.markAllAsTouched();
      return;
    }

    const isCustomer = !!this.contactForm.get('isCustomer')?.value;
    const isSupplier = !!this.contactForm.get('isSupplier')?.value;
    if (!isCustomer && !isSupplier) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Relationship Required',
        detail: 'Please select at least one relationship type (Customer, Supplier, or Both).',
      });
      return;
    }

    const isTenant = !!this.contactForm.get('isTenant')?.value;
    const counterpartyKey = this.contactForm.get('counterpartyKey')?.value?.trim() || null;

    if (isTenant && !counterpartyKey) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Network Key Required',
        detail: 'Please enter a Counterparty Network Key to connect as a Merra Organization.',
      });
      return;
    }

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

    this.isSubmitting = true;
    const formValue = { ...this.contactForm.value };
    const suffix = formValue.accountNumberSuffix?.trim();
    const payload = {
      ...formValue,
      ccEmail: formValue.ccEmail?.trim() || null,
      accountNumber: suffix ? `${this.currentPrefix}-${suffix}` : null,
      isTenant,
      counterpartyKey,
      excludeFromInvoiceReminders: this.canManageInvoiceReminders && isCustomer
        ? !!formValue.excludeFromInvoiceReminders
        : false,
      paymentTerms,
    };
    delete payload.accountNumberSuffix;

    this.contactService.createContact(payload).subscribe({
      next: (res: Config) => {
        this.isSubmitting = false;
        if (res.success) {
          this.messageService.add({
            severity: 'success',
            summary: 'Success',
            detail: res.message || 'Contact created successfully',
          });
          if (this.isSidebar) {
            this.contactCreated.emit();
          } else {
            this.router.navigate(['/main/contacts']);
          }
        } else {
          this.messageService.add({
            severity: 'error',
            summary: 'Error',
            detail: res.message || 'Failed to create contact',
          });
        }
      },
      error: (err) => {
        this.isSubmitting = false;
        const msg = err.error?.message || err.message || 'Failed to create contact';
        if (
          err.status === 409 ||
          msg.toLowerCase().includes('already exists') ||
          msg.toLowerCase().includes('account number')
        ) {
          this.accountNumberExistsError = msg;
          this.contactForm.get('accountNumberSuffix')?.setErrors({
            ...this.contactForm.get('accountNumberSuffix')?.errors,
            alreadyExists: true,
          });
          this.contactForm.get('accountNumberSuffix')?.markAsTouched();
        }
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: msg,
        });
        this.cdr.markForCheck();
      },
    });
  }

  toggleAdvancedSettings(): void {
    this.showAdvancedSettings = !this.showAdvancedSettings;
  }

  onCancel(): void {
    if (this.isSidebar) {
      this.cancelled.emit();
    } else {
      this.router.navigate(['/main/contacts']);
    }
  }
}
