import { Component, OnInit, OnDestroy, ChangeDetectorRef, ViewChild } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterModule } from '@angular/router';
import { AbstractControl, FormBuilder, FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { DatePickerModule } from 'primeng/datepicker';
import { InputTextModule } from 'primeng/inputtext';
import { TextareaModule } from 'primeng/textarea';
import { Select, SelectModule } from 'primeng/select';
import { TableModule } from 'primeng/table';
import { SplitButtonModule } from 'primeng/splitbutton';
import { DialogModule } from 'primeng/dialog';
import { DrawerModule } from 'primeng/drawer';
import { CheckboxModule } from 'primeng/checkbox';
import { TooltipModule } from 'primeng/tooltip';
import { MenuItem, MessageService } from 'primeng/api';
import { InvoiceService } from '../../../../shared/services/invoice-service';
import { ContactService } from '../../../../shared/services/contact-service';
import { AccountService } from '../../../../shared/services/account-service';
import { LineItemService } from '../../../../shared/services/line-item-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { ContactDetailResponse, CreateContactRequest, UpdateContactRequest } from '../../../../shared/models/contacts';
import { CatalogLineItem } from '../../../../shared/models/line-item';
import { CurrentOrganizationResponse, PaymentTerms } from '../../../../shared/models/organization';
import { InvoiceLogoMode } from '../../../../shared/models/invoice';
import {
  EffectivePaymentTermResolution,
  calculateDueDateFromTerm,
  formatPaymentTermSummary,
  resolveEffectivePaymentTerm,
} from '../../../../shared/utils/payment-terms.util';
import { InvoicePreview, InvoicePreviewData } from '../invoice-preview/invoice-preview';

export interface InvoiceLineItem {
  lineItemId: string | null;
  itemCode: string;
  itemName: string;
  description: string;
  quantity: number;
  price: number;
  account: string;
  taxRate: number; // percentage, e.g. 15 or 0
  amount: number;  // calculated
}

export interface CatalogLineItemOption extends CatalogLineItem {
  displayLabel: string;
}

export interface InvoiceContactOption {
  id: string;
  name: string;
  isCustomer: boolean;
  isSupplier: boolean;
  typeLabel: 'Customer' | 'Supplier' | 'Both' | 'None';
  typeInitials: 'CT' | 'SP' | 'BT' | '';
  displayName: string;
  accountNumber?: string;
  emailAddress?: string;
  ccEmail?: string;
  paymentTerms?: PaymentTerms | null;
}

@Component({
  selector: 'app-new-invoice',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    ReactiveFormsModule,
    FormsModule,
    ButtonModule,
    DatePickerModule,
    InputTextModule,
    TextareaModule,
    SelectModule,
    TableModule,
    SplitButtonModule,
    DialogModule,
    DrawerModule,
    CheckboxModule,
    TooltipModule,
    InvoicePreview
  ],
  templateUrl: './new-invoice.html',
  styleUrl: './new-invoice.scss',
})
export class NewInvoice implements OnInit, OnDestroy {
  invoiceForm!: FormGroup;

  // New Contact Dialog
  showNewContactDialog = false;
  newContactForm!: FormGroup;
  isSubmittingContact = false;

  // CC Email Right Side Drawer
  showCcEmailDrawer = false;
  isLoadingCcContact = false;
  isSavingCcEmail = false;
  ccEmailContactDetail: ContactDetailResponse | null = null;
  ccEmailControl = new FormControl<string>('', [Validators.email]);

  // Invoice Number State
  customerInvoiceExistsError: string | null = null;
  isCheckingInvoiceNumber = false;

  // Form submission state
  isSubmitting = false;

  // Live Default Template Preview state
  showLiveTemplate = false;
  showTemplateManageDrawer = false;
  currentOrg: CurrentOrganizationResponse | null = null;
  selectedContactDetail: ContactDetailResponse | null = null;
  logoMode: InvoiceLogoMode = 'MERRA';
  orgProfileLogoUrl: string | null = null;
  customLogoDataUrl: string | null = null;
  customLogoFileName: string | null = null;

  // Payment terms state for default due date calculation
  orgPaymentTerms: PaymentTerms | null = null;
  dueDateManuallyOverridden = false;

  // Dropdown list options
  types = [
    { code: 'CUSTOMER_INVOICE', name: 'Customer Invoice (Sales)' },
    { code: 'SUPPLIER_INVOICE', name: 'Supplier Invoice (Bills)' }
  ];

  contacts: InvoiceContactOption[] = [];

  lineAmountTypesOptions = [
    { value: 'EXCLUSIVE', label: 'Tax Exclusive' },
    { value: 'INCLUSIVE', label: 'Tax Inclusive' },
    { value: 'NO_TAX', label: 'No Tax' }
  ];

  accounts = [
    { code: '400', name: 'Sales Revenue (400)' },
    { code: '410', name: 'Service Income (410)' },
    { code: '500', name: 'Office Expenses (500)' },
    { code: '510', name: 'Marketing & Advertising (510)' },
    { code: '530', name: 'Cost of Goods Sold (530)' },
    { code: '200', name: 'Accounts Payable (200)' }
  ];

  taxRates = [
    { value: 15, label: 'Standard (15%)' },
    { value: 5, label: 'Reduced (5%)' },
    { value: 0, label: 'Tax Exempt (0%)' }
  ];

  // Predefined catalog line items
  catalogLineItems: CatalogLineItemOption[] = [];
  isLoadingCatalogItems = false;
  showNoLineItemsDialog = false;
  activeItemRowIndex: number | null = null;
  @ViewChild('activeSelect') activeSelect?: Select;

  // Table variables
  lineItems: InvoiceLineItem[] = [];

  // Totals calculations
  subTotal = 0;
  totalTax = 0;
  grandTotal = 0;

  // Split button items
  approveItems: MenuItem[] = [
    { label: 'Approve Only', command: () => this.saveInvoice('AUTHORISED') },
    { label: 'Approve & Email', command: () => this.saveInvoice('AUTHORISED') },
    { label: 'Approve & Print', command: () => this.saveInvoice('AUTHORISED') }
  ];

  saveItems: MenuItem[] = [
    { label: 'Save as Draft', command: () => this.saveInvoice('DRAFT') },
    { label: 'Save & Submit', command: () => this.saveInvoice('SUBMITTED') }
  ];

  constructor(
    private readonly fb: FormBuilder,
    private readonly messageService: MessageService,
    private readonly invoiceService: InvoiceService,
    private readonly contactService: ContactService,
    private readonly accountService: AccountService,
    private readonly lineItemService: LineItemService,
    private readonly organizationService: OrganizationService,
    private readonly router: Router,
    private readonly cdr: ChangeDetectorRef
  ) {}

  openNewContactDialog(event?: Event): void {
    if (event) {
      event.stopPropagation();
    }
    this.initContactForm();
    this.showNewContactDialog = true;
  }

  goToCreateContact(event: Event): void {
    this.openNewContactDialog(event);
  }

  onCloseNewContactDialog(): void {
    this.showNewContactDialog = false;
    this.isSubmittingContact = false;
  }

  private initContactForm(): void {
    this.newContactForm = this.fb.group({
      name: ['', [Validators.required, Validators.minLength(2)]],
      isSupplier: [false],
      isCustomer: [true],
      contactStatus: ['ACTIVE']
    });
  }

  saveNewContact(): void {
    if (this.newContactForm.invalid) {
      this.newContactForm.markAllAsTouched();
      return;
    }

    const isCustomer = !!this.newContactForm.get('isCustomer')?.value;
    const isSupplier = !!this.newContactForm.get('isSupplier')?.value;
    if (!isCustomer && !isSupplier) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Relationship Required',
        detail: 'Please select at least one relationship type (Customer, Supplier, or Both).',
        life: 3000
      });
      return;
    }

    this.isSubmittingContact = true;
    const formValue = { ...this.newContactForm.value };
    const payload: CreateContactRequest = {
      name: formValue.name?.trim(),
      contactStatus: 'ACTIVE',
      isCustomer,
      isSupplier
    };

    this.contactService.createContact(payload).subscribe({
      next: (res: any) => {
        this.isSubmittingContact = false;
        if (res.success) {
          this.messageService.add({
            severity: 'success',
            summary: 'Success',
            detail: res.message || 'Contact created successfully',
            life: 3000
          });

          const newContactId = res.data?.contactId;
          const newContactName = res.data?.contactName || payload.name;

          if (newContactId) {
            const isCust = !!payload.isCustomer;
            const isSupp = !!payload.isSupplier;
            const typeLabel: 'Customer' | 'Supplier' | 'Both' | 'None' =
              isCust && isSupp ? 'Both' : isCust ? 'Customer' : isSupp ? 'Supplier' : 'None';
            const typeInitials: 'CT' | 'SP' | 'BT' | '' =
              isCust && isSupp ? 'BT' : isCust ? 'CT' : isSupp ? 'SP' : '';
            const newEntry: InvoiceContactOption = {
              id: String(newContactId),
              name: newContactName,
              isCustomer: isCust,
              isSupplier: isSupp,
              typeLabel,
              typeInitials,
              displayName: typeInitials ? `${newContactName} (${typeInitials})` : newContactName
            };
            const existingIndex = this.contacts.findIndex(c => c.id === newEntry.id);
            if (existingIndex >= 0) {
              this.contacts[existingIndex] = newEntry;
            } else {
              this.contacts = [...this.contacts, newEntry];
            }
            this.invoiceForm.patchValue({ contact: newEntry.id });
          } else {
            this.loadContacts(payload.name);
          }

          this.showNewContactDialog = false;
          this.validateContactInvoiceTypeMatch();
          this.cdr.markForCheck();
        } else {
          this.messageService.add({
            severity: 'error',
            summary: 'Error',
            detail: res.message || 'Failed to create contact',
            life: 3000
          });
        }
      },
      error: (err) => {
        this.isSubmittingContact = false;
        const msg = err.error?.message || err.message || 'Failed to create contact';
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: msg,
          life: 3000
        });
        this.cdr.markForCheck();
      }
    });
  }

  ngOnInit(): void {
    this.initContactForm();

    this.invoiceForm = this.fb.group({
      invoiceNumber: [''],
      customerInvoiceSuffix: [''],
      type: ['', Validators.required],
      contact: ['', Validators.required],
      lineAmountTypes: ['EXCLUSIVE', Validators.required],
      date: [new Date(), Validators.required],
      dueDate: [new Date(Date.now() + 30 * 24 * 60 * 60 * 1000), Validators.required],
      reference: [''],
      note: ['', Validators.maxLength(2000)]
    });

    this.addLineItem();

    this.invoiceForm.get('lineAmountTypes')?.valueChanges.subscribe(() => {
      this.calculateTotals();
    });

    this.invoiceForm.get('contact')?.valueChanges.subscribe(() => {
      this.syncInvoiceTypeForSelectedContact();
      this.validateContactInvoiceTypeMatch();
      this.dueDateManuallyOverridden = false;
      this.applyDefaultDueDateFromTerms();
      this.loadSelectedContactDetail();
    });

    this.invoiceForm.get('type')?.valueChanges.subscribe(() => {
      this.validateContactInvoiceTypeMatch();
      this.updateInvoiceNumberValidation();
      this.dueDateManuallyOverridden = false;
      this.applyDefaultDueDateFromTerms();
    });

    this.invoiceForm.get('date')?.valueChanges.subscribe((newIssueDate) => {
      if (!this.dueDateManuallyOverridden && this.applyDefaultDueDateFromTerms()) {
        return;
      }
      this.validateInvoiceDates();
      const dueDateVal = this.invoiceForm.get('dueDate')?.value;
      if (newIssueDate && dueDateVal) {
        const dIssue = new Date(newIssueDate);
        const dDue = new Date(dueDateVal);
        dIssue.setHours(0, 0, 0, 0);
        dDue.setHours(0, 0, 0, 0);
        if (dDue.getTime() < dIssue.getTime()) {
          const newDue = new Date(dIssue.getTime() + 30 * 24 * 60 * 60 * 1000);
          this.invoiceForm.get('dueDate')?.setValue(newDue, { emitEvent: false });
          this.validateInvoiceDates();
        }
      }
    });

    this.invoiceForm.get('dueDate')?.valueChanges.subscribe(() => {
      this.dueDateManuallyOverridden = true;
      this.validateInvoiceDates();
    });

    this.validateInvoiceDates();

    this.invoiceForm.get('invoiceNumber')?.valueChanges.subscribe((val: string) => {
      if (this.isCurrentTypeCustomerInvoice) {
        if (!val) {
          if (this.invoiceForm.get('customerInvoiceSuffix')?.value) {
            this.invoiceForm.get('customerInvoiceSuffix')?.setValue('', { emitEvent: false });
          }
        } else {
          const suffix = val.replace(/^INV-?/i, '').replace(/[^0-9-]/g, '').slice(0, 9);
          if (this.invoiceForm.get('customerInvoiceSuffix')?.value !== suffix) {
            this.invoiceForm.get('customerInvoiceSuffix')?.setValue(suffix, { emitEvent: false });
          }
        }
      }
    });

    this.updateInvoiceNumberValidation();
    this.loadInvoiceMetadata();
    this.loadCurrentOrganization();
    this.loadOrganizationProfileImage();
    this.loadOrganizationPaymentTerms();
    this.loadContacts();
    this.loadAccounts();
    this.loadCatalogLineItems();
  }

  ngOnDestroy(): void {
    if (this.orgProfileLogoUrl) {
      URL.revokeObjectURL(this.orgProfileLogoUrl);
      this.orgProfileLogoUrl = null;
    }
  }

  loadOrganizationProfileImage(): void {
    this.organizationService.getProfileImage().subscribe({
      next: (blob) => {
        if (blob && blob.size > 0) {
          if (this.orgProfileLogoUrl) {
            URL.revokeObjectURL(this.orgProfileLogoUrl);
          }
          this.orgProfileLogoUrl = URL.createObjectURL(blob);
          this.cdr.markForCheck();
        }
      },
      error: () => {
        // 404 means organization has no profile image yet
        this.orgProfileLogoUrl = null;
      },
    });
  }

  selectLogoMode(mode: InvoiceLogoMode): void {
    if (mode === 'ORGANIZATION' && !this.orgProfileLogoUrl) {
      this.messageService.add({
        severity: 'info',
        summary: 'No Organization Logo',
        detail: 'No organization profile image was found. Click "Upload Logo" to add a logo for this invoice.',
        life: 3500,
      });
      return;
    }
    this.logoMode = mode;
    this.cdr.markForCheck();
  }

  onCustomLogoSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) {
      return;
    }
    input.value = '';

    const allowedTypes = ['image/png', 'image/jpeg', 'image/webp', 'image/svg+xml'];
    if (!allowedTypes.includes(file.type)) {
      this.messageService.add({
        severity: 'error',
        summary: 'Unsupported File',
        detail: 'Please upload a PNG, JPEG, WEBP, or SVG image.',
        life: 3500,
      });
      return;
    }

    const maxBytes = 2 * 1024 * 1024;
    if (file.size > maxBytes) {
      this.messageService.add({
        severity: 'error',
        summary: 'File Too Large',
        detail: 'Logo image must be 2 MB or smaller.',
        life: 3500,
      });
      return;
    }

    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        this.customLogoDataUrl = reader.result;
        this.customLogoFileName = file.name;
        this.logoMode = 'CUSTOM';
        this.cdr.markForCheck();
      }
    };
    reader.readAsDataURL(file);
  }

  loadCurrentOrganization(): void {
    this.organizationService.getCurrentOrganization().subscribe({
      next: (res) => {
        if (res?.success && 'data' in res) {
          this.currentOrg = (res.data as CurrentOrganizationResponse) || null;
          this.cdr.markForCheck();
        }
      },
      error: () => {
        this.currentOrg = null;
      },
    });
  }

  private loadSelectedContactDetail(): void {
    const contactId = this.invoiceForm?.get('contact')?.value;
    if (!contactId) {
      this.selectedContactDetail = null;
      return;
    }
    this.contactService.getContactById(contactId).subscribe({
      next: (res) => {
        if (res?.success && res.data && this.invoiceForm?.get('contact')?.value === contactId) {
          this.selectedContactDetail = res.data;
          this.cdr.markForCheck();
        }
      },
      error: () => {
        if (this.invoiceForm?.get('contact')?.value === contactId) {
          this.selectedContactDetail = null;
        }
      },
    });
  }

  setLiveTemplateMode(enabled: boolean): void {
    this.showLiveTemplate = enabled;
  }

  openTemplateManageDrawer(): void {
    this.showTemplateManageDrawer = true;
  }

  closeTemplateManageDrawer(): void {
    this.showTemplateManageDrawer = false;
  }

  loadOrganizationPaymentTerms(): void {
    this.organizationService.getPaymentTerms().subscribe({
      next: (res) => {
        if (res?.success && 'data' in res) {
          this.orgPaymentTerms = (res.data as PaymentTerms) || null;
          if (!this.dueDateManuallyOverridden) {
            this.applyDefaultDueDateFromTerms();
          }
          this.cdr.markForCheck();
        }
      },
      error: () => {
        this.orgPaymentTerms = null;
      },
    });
  }

  get effectivePaymentTermResolution(): EffectivePaymentTermResolution {
    const selectedContact = this.getSelectedContact();
    return resolveEffectivePaymentTerm(
      this.orgPaymentTerms,
      selectedContact?.paymentTerms,
      this.isCurrentTypeSupplierInvoice
    );
  }

  get activePaymentTermHint(): string | null {
    const res = this.effectivePaymentTermResolution;
    if (!res.term) {
      return null;
    }
    const kind = this.isCurrentTypeSupplierInvoice ? 'bills' : 'sales';
    const prefix = res.source === 'CONTACT' ? 'Contact terms' : 'Org default';
    return `${prefix}: ${formatPaymentTermSummary(res.term, kind)}`;
  }

  applyDefaultDueDateFromTerms(force = false): boolean {
    const resolution = this.effectivePaymentTermResolution;
    if (!resolution.term) {
      return false;
    }
    const issueDateVal = this.invoiceForm?.get('date')?.value;
    if (!issueDateVal) {
      return false;
    }
    const computedDue = calculateDueDateFromTerm(issueDateVal, resolution.term);
    if (!computedDue) {
      return false;
    }
    if (force) {
      this.dueDateManuallyOverridden = false;
    }
    this.invoiceForm.get('dueDate')?.setValue(computedDue, { emitEvent: false });
    this.validateInvoiceDates();
    this.cdr.markForCheck();
    return true;
  }

  loadCatalogLineItems(): void {
    this.isLoadingCatalogItems = true;
    this.lineItemService.getAll().subscribe({
      next: (res) => {
        this.isLoadingCatalogItems = false;
        if (res.success && Array.isArray(res.data)) {
          this.catalogLineItems = res.data.map((item) => ({
            ...item,
            quantity: Number(item.quantity) || 1,
            unitAmount: Number(item.unitAmount) || 0,
            displayLabel: item.itemCode ? `${item.itemCode} — ${item.name}` : item.name,
          }));
          if (this.catalogLineItems.length === 0) {
            this.showNoLineItemsDialog = true;
          }
        } else {
          this.catalogLineItems = [];
          this.showNoLineItemsDialog = true;
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.isLoadingCatalogItems = false;
        this.catalogLineItems = [];
        this.cdr.markForCheck();
      },
    });
  }

  loadAccounts(): void {
    this.accountService.getAllAccounts().subscribe({
      next: (res) => {
        if (res.success && Array.isArray(res.data) && res.data.length > 0) {
          const activeAccounts = res.data.filter(a => a.status !== 'ARCHIVED');
          if (activeAccounts.length > 0) {
            this.accounts = activeAccounts.map(a => ({
              code: a.code,
              name: `${a.accountName} (${a.code})`
            }));
            this.cdr.markForCheck();
          }
        }
      },
      error: () => {
        // Keep fallback default accounts if API call fails
      }
    });
  }

  loadInvoiceMetadata(): void {
    this.invoiceService.getInvoiceMetadata().subscribe({
      next: (res) => {
        if (res.success && res.data) {
          const metadata = res.data;
          
          if (metadata.invoiceTypes && metadata.invoiceTypes.length > 0) {
            this.types = metadata.invoiceTypes.map(t => ({
              code: t.id,
              name: t.name
            }));
            this.invoiceForm.patchValue({ type: this.types[0].code });
            this.syncInvoiceTypeForSelectedContact();
            this.validateContactInvoiceTypeMatch();
            this.updateInvoiceNumberValidation();
            if (!this.dueDateManuallyOverridden) {
              this.applyDefaultDueDateFromTerms();
            }
          }

          if (metadata.lineAmountTypes && metadata.lineAmountTypes.length > 0) {
            this.lineAmountTypesOptions = metadata.lineAmountTypes.map(lat => ({
              value: lat.name.replace(' ', '_').toUpperCase(),
              label: lat.name
            }));
          }
        }
      },
      error: (err) => {
        console.error('Failed to load invoice metadata:', err);
        this.messageService.add({ severity: 'error', summary: 'Error', detail: 'Error loading invoice metadata.', life: 3000 });
      }
    });
  }

  loadContacts(selectContactName?: string): void {
    this.contactService.getAllContacts().subscribe({
      next: (res) => {
        if (res.success && 'data' in res) {
          const contactList = res.data as any[];
          if (contactList && contactList.length > 0) {
            this.contacts = contactList.map(c => {
              const isCustomer = !!c.isCustomer;
              const isSupplier = !!c.isSupplier;
              const typeLabel: 'Customer' | 'Supplier' | 'Both' | 'None' =
                isCustomer && isSupplier ? 'Both' : isCustomer ? 'Customer' : isSupplier ? 'Supplier' : 'None';
              const typeInitials: 'CT' | 'SP' | 'BT' | '' =
                isCustomer && isSupplier ? 'BT' : isCustomer ? 'CT' : isSupplier ? 'SP' : '';
              return {
                id: c.contactId,
                name: c.contactName,
                isCustomer,
                isSupplier,
                typeLabel,
                typeInitials,
                displayName: typeInitials ? `${c.contactName} (${typeInitials})` : c.contactName,
                accountNumber: c.accountNumber || undefined,
                emailAddress: c.emailAddress || undefined,
                ccEmail: c.ccEmail || undefined,
                paymentTerms: c.paymentTerms || null
              };
            });
            if (selectContactName) {
              const matched = this.contacts.find(c => c.name === selectContactName);
              if (matched) {
                this.invoiceForm.patchValue({ contact: matched.id });
              }
            }
            this.validateContactInvoiceTypeMatch();
          }
        }
      },
      error: (err) => {
        console.error('Failed to load contacts:', err);
        this.messageService.add({ severity: 'error', summary: 'Error', detail: 'Error loading contacts.', life: 3000 });
      }
    });
  }

  getSelectedContact(): InvoiceContactOption | undefined {
    const contactId = this.invoiceForm?.get('contact')?.value;
    return this.contacts.find(c => c.id === contactId);
  }

  openCcEmailDrawer(): void {
    const selected = this.getSelectedContact();
    if (!selected) {
      return;
    }

    this.showCcEmailDrawer = true;
    this.isLoadingCcContact = true;
    this.ccEmailContactDetail = null;
    this.ccEmailControl.setValue(selected.ccEmail || '');
    this.ccEmailControl.markAsPristine();
    this.ccEmailControl.markAsUntouched();

    this.contactService.getContactById(selected.id).subscribe({
      next: (res) => {
        this.isLoadingCcContact = false;
        if (res.success && res.data) {
          this.ccEmailContactDetail = res.data;
          if (this.ccEmailControl.pristine) {
            this.ccEmailControl.setValue(res.data.ccEmail || '');
          }
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.isLoadingCcContact = false;
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: 'Failed to load contact details.',
          life: 3000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  closeCcEmailDrawer(): void {
    if (this.isSavingCcEmail) {
      return;
    }
    this.showCcEmailDrawer = false;
    this.ccEmailContactDetail = null;
  }

  saveCcEmail(): void {
    this.ccEmailControl.markAsTouched();
    if (this.ccEmailControl.invalid) {
      return;
    }

    const detail = this.ccEmailContactDetail;
    const selected = this.getSelectedContact();
    if (!detail || !selected) {
      return;
    }

    const trimmedCc = (this.ccEmailControl.value || '').trim();
    const payload: UpdateContactRequest = {
      name: detail.name,
      firstName: detail.firstName ?? null,
      lastName: detail.lastName ?? null,
      emailAddress: detail.emailAddress ?? null,
      ccEmail: trimmedCc || null,
      accountNumber: detail.accountNumber ?? null,
      isSupplier: detail.isSupplier,
      isCustomer: detail.isCustomer,
      taxNumber: detail.taxNumber ?? null,
      companyNumber: detail.companyNumber ?? null,
      contactStatus: detail.contactStatus || 'ACTIVE',
      isTenant: detail.isTenant ?? false,
      counterpartyKey: detail.counterpartyKey ?? null,
      excludeFromInvoiceReminders: detail.excludeFromInvoiceReminders ?? false,
      paymentTerms: detail.paymentTerms ?? null,
    };

    this.isSavingCcEmail = true;
    this.contactService.updateContact(detail.contactId, payload).subscribe({
      next: (res) => {
        this.isSavingCcEmail = false;
        if (res.success) {
          const updatedCc = res.data?.ccEmail || (trimmedCc || undefined);
          this.contacts = this.contacts.map((c) =>
            c.id === detail.contactId ? { ...c, ccEmail: updatedCc } : c
          );
          this.messageService.add({
            severity: 'success',
            summary: 'CC Email Saved',
            detail: updatedCc
              ? `Updated CC email for ${detail.name} to ${updatedCc}.`
              : `Removed CC email for ${detail.name}.`,
            life: 3000,
          });
          this.showCcEmailDrawer = false;
          this.ccEmailContactDetail = null;
        } else {
          this.messageService.add({
            severity: 'error',
            summary: 'Error',
            detail: res.message || 'Failed to update CC email.',
            life: 3000,
          });
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isSavingCcEmail = false;
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: err?.error?.message || 'Failed to update CC email.',
          life: 3000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  getSelectedInvoiceType(): { code: string; name: string } | undefined {
    const typeCode = this.invoiceForm?.get('type')?.value;
    return this.types.find(t => t.code === typeCode);
  }

  private syncInvoiceTypeForSelectedContact(): void {
    const contact = this.getSelectedContact();
    if (!contact || this.types.length === 0) {
      return;
    }

    // Contacts marked as both Customer and Supplier can use either invoice type
    if (contact.isCustomer && contact.isSupplier) {
      return;
    }

    const targetType = contact.isSupplier
      ? this.types.find(t => this.isSupplierInvoice(t.code) || this.isSupplierInvoice(t.name))
      : contact.isCustomer
        ? this.types.find(t => this.isCustomerInvoice(t.code) || this.isCustomerInvoice(t.name))
        : undefined;

    const typeControl = this.invoiceForm?.get('type');
    if (targetType && typeControl && typeControl.value !== targetType.code) {
      typeControl.setValue(targetType.code);
    }
  }

  get noteControl(): FormControl {
    return this.invoiceForm.get('note') as FormControl;
  }

  private isCustomerInvoice(typeCodeOrName?: string): boolean {
    if (!typeCodeOrName) return false;
    const val = typeCodeOrName.toUpperCase();
    return val.includes('CUSTOMER') || val.includes('RECEIVABLE') || val.includes('SALES');
  }

  private isSupplierInvoice(typeCodeOrName?: string): boolean {
    if (!typeCodeOrName) return false;
    const val = typeCodeOrName.toUpperCase();
    return val.includes('SUPPLIER') || val.includes('PAYABLE') || val.includes('BILL');
  }

  get contactTypeMismatchError(): string | null {
    const contact = this.getSelectedContact();
    const invType = this.getSelectedInvoiceType();
    if (!contact || !invType) {
      return null;
    }

    // Contacts marked as 'Both' can be used for both Customer and Supplier invoices
    if (contact.isCustomer && contact.isSupplier) {
      return null;
    }

    const isCustType = this.isCustomerInvoice(invType.code) || this.isCustomerInvoice(invType.name);
    const isSuppType = this.isSupplierInvoice(invType.code) || this.isSupplierInvoice(invType.name);

    if (isCustType && !contact.isCustomer) {
      return `Cannot create a ${invType.name} because '${contact.name}' is only a Supplier, not a Customer.`;
    }

    if (isSuppType && !contact.isSupplier) {
      return `Cannot create a ${invType.name} because '${contact.name}' is only a Customer, not a Supplier.`;
    }

    return null;
  }

  get isCurrentTypeCustomerInvoice(): boolean {
    const invType = this.getSelectedInvoiceType();
    if (!invType) return true;
    return this.isCustomerInvoice(invType.code) || this.isCustomerInvoice(invType.name);
  }

  get isCurrentTypeSupplierInvoice(): boolean {
    const invType = this.getSelectedInvoiceType();
    if (!invType) return false;
    return this.isSupplierInvoice(invType.code) || this.isSupplierInvoice(invType.name);
  }

  get minDueDate(): Date {
    const issueDateVal = this.invoiceForm?.get('date')?.value;
    if (issueDateVal) {
      const d = new Date(issueDateVal);
      if (!isNaN(d.getTime())) {
        d.setHours(0, 0, 0, 0);
        return d;
      }
    }
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    return today;
  }

  validateInvoiceDates(): void {
    const dateCtrl = this.invoiceForm?.get('date');
    const dueDateCtrl = this.invoiceForm?.get('dueDate');
    if (!dateCtrl || !dueDateCtrl) return;

    const issueDateVal = dateCtrl.value;
    const dueDateVal = dueDateCtrl.value;

    if (!issueDateVal || !dueDateVal) {
      if (dueDateCtrl.hasError('dueDateBeforeIssueDate')) {
        const errors = { ...dueDateCtrl.errors };
        delete errors['dueDateBeforeIssueDate'];
        dueDateCtrl.setErrors(Object.keys(errors).length ? errors : null);
      }
      return;
    }

    const issueDate = new Date(issueDateVal);
    const dueDate = new Date(dueDateVal);
    issueDate.setHours(0, 0, 0, 0);
    dueDate.setHours(0, 0, 0, 0);

    if (dueDate.getTime() < issueDate.getTime()) {
      dueDateCtrl.setErrors({
        ...dueDateCtrl.errors,
        dueDateBeforeIssueDate: true
      });
    } else {
      if (dueDateCtrl.hasError('dueDateBeforeIssueDate')) {
        const errors = { ...dueDateCtrl.errors };
        delete errors['dueDateBeforeIssueDate'];
        dueDateCtrl.setErrors(Object.keys(errors).length ? errors : null);
      }
    }
    this.cdr.markForCheck();
  }

  onCustomerInvoiceSuffixInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    let val = input.value.replace(/^INV-?/i, '').replace(/[^0-9-]/g, '');
    if (val.length > 9) {
      val = val.slice(0, 9);
    }
    input.value = val;
    this.invoiceForm.get('customerInvoiceSuffix')?.setValue(val, { emitEvent: false });
    const fullNumber = val ? `INV-${val}` : '';
    this.invoiceForm.get('invoiceNumber')?.setValue(fullNumber, { emitEvent: false });
    this.validateCustomerInvoiceDuplication();
  }

  onSupplierInvoiceInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    let val = input.value;
    if (val.length > 13) {
      val = val.slice(0, 13);
    }
    input.value = val;
    this.invoiceForm.get('invoiceNumber')?.setValue(val, { emitEvent: false });
  }

  validateCustomerInvoiceDuplication(): void {
    const suffix = this.invoiceForm.get('customerInvoiceSuffix')?.value?.trim();
    if (!suffix || suffix.length < 4) {
      this.customerInvoiceExistsError = null;
      if (this.invoiceForm.get('customerInvoiceSuffix')?.hasError('alreadyExists')) {
        const errors = { ...this.invoiceForm.get('customerInvoiceSuffix')?.errors };
        delete errors['alreadyExists'];
        this.invoiceForm.get('customerInvoiceSuffix')?.setErrors(Object.keys(errors).length ? errors : null);
      }
      return;
    }

    const fullInvoiceNumber = `INV-${suffix}`;
    if (fullInvoiceNumber.length > 13) {
      return;
    }

    this.isCheckingInvoiceNumber = true;
    this.invoiceService.checkInvoiceNumberExists(fullInvoiceNumber).subscribe({
      next: (res) => {
        this.isCheckingInvoiceNumber = false;
        if (res.data) {
          this.customerInvoiceExistsError = `Customer invoice number '${fullInvoiceNumber}' already exists for this organization`;
          this.invoiceForm.get('customerInvoiceSuffix')?.setErrors({
            ...this.invoiceForm.get('customerInvoiceSuffix')?.errors,
            alreadyExists: true
          });
        } else {
          this.customerInvoiceExistsError = null;
          if (this.invoiceForm.get('customerInvoiceSuffix')?.hasError('alreadyExists')) {
            const errors = { ...this.invoiceForm.get('customerInvoiceSuffix')?.errors };
            delete errors['alreadyExists'];
            this.invoiceForm.get('customerInvoiceSuffix')?.setErrors(Object.keys(errors).length ? errors : null);
          }
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.isCheckingInvoiceNumber = false;
        this.customerInvoiceExistsError = null;
        this.cdr.markForCheck();
      }
    });
  }

  updateInvoiceNumberValidation(): void {
    const control = this.invoiceForm?.get('invoiceNumber');
    const suffixControl = this.invoiceForm?.get('customerInvoiceSuffix');
    if (!control || !suffixControl) return;

    if (this.isCurrentTypeSupplierInvoice) {
      this.customerInvoiceExistsError = null;
      suffixControl.clearValidators();
      suffixControl.setErrors(null);
      control.setValidators([Validators.required, Validators.maxLength(13)]);
    } else {
      control.setValidators([
        (ctrl: AbstractControl) => {
          const val = ctrl.value?.trim();
          if (!val) return null; // optional
          if (!val.toUpperCase().startsWith('INV-')) {
            return { invalidPrefix: true };
          }
          if (val.length > 13) {
            return { maxlength: true };
          }
          return null;
        }
      ]);

      suffixControl.setValidators([
        (ctrl: AbstractControl) => {
          const val = ctrl.value?.trim();
          if (!val) return null; // optional
          if (val.length > 9) {
            return { maxlength: true };
          }
          if (!/^[0-9-]+$/.test(val)) {
            return { invalidSuffix: true };
          }
          return null;
        }
      ]);
    }
    control.updateValueAndValidity();
    suffixControl.updateValueAndValidity();
    this.cdr.markForCheck();
  }

  validateContactInvoiceTypeMatch(): void {
    const error = this.contactTypeMismatchError;
    const contactControl = this.invoiceForm?.get('contact');
    const typeControl = this.invoiceForm?.get('type');

    if (error) {
      contactControl?.setErrors({ ...contactControl.errors, contactTypeMismatch: true });
      typeControl?.setErrors({ ...typeControl.errors, contactTypeMismatch: true });
    } else {
      if (contactControl?.hasError('contactTypeMismatch')) {
        const errors = { ...contactControl.errors };
        delete errors['contactTypeMismatch'];
        contactControl.setErrors(Object.keys(errors).length ? errors : null);
      }
      if (typeControl?.hasError('contactTypeMismatch')) {
        const errors = { ...typeControl.errors };
        delete errors['contactTypeMismatch'];
        typeControl.setErrors(Object.keys(errors).length ? errors : null);
      }
    }
    this.cdr.markForCheck();
  }

  addLineItem(): void {
    this.lineItems = [
      ...this.lineItems,
      {
        lineItemId: null,
        itemCode: '',
        itemName: '',
        description: '',
        quantity: 1,
        price: 0,
        account: '400',
        taxRate: 15,
        amount: 0
      }
    ];
    this.calculateTotals();
  }

  activateItemSelect(rowIndex: number, event?: Event): void {
    event?.stopPropagation();
    this.activeItemRowIndex = rowIndex;
    this.cdr.detectChanges();
    setTimeout(() => {
      this.activeSelect?.show(true);
    }, 0);
  }

  closeItemSelect(rowIndex: number): void {
    if (this.activeItemRowIndex === rowIndex) {
      this.activeItemRowIndex = null;
      this.cdr.markForCheck();
    }
  }

  getAccountLabel(code: string): string {
    const found = this.accounts.find((a) => a.code === code);
    return found ? found.name : code || '';
  }

  getTaxRateLabel(rate: number): string {
    const found = this.taxRates.find((t) => t.value === rate);
    return found ? found.label : `${rate ?? 0}%`;
  }

  goToLineItemSettings(event?: Event): void {
    if (event) {
      event.preventDefault();
      event.stopPropagation();
    }
    this.activeItemRowIndex = null;
    this.showNoLineItemsDialog = false;
    this.router.navigate(['/main/invoice/line-items']);
  }

  closeNoLineItemsDialog(): void {
    this.showNoLineItemsDialog = false;
    this.cdr.markForCheck();
  }

  onCatalogItemSelect(row: InvoiceLineItem, selectedId: string | null): void {
    if (!selectedId) {
      row.lineItemId = null;
      row.itemCode = '';
      row.itemName = '';
      row.description = '';
      row.quantity = 1;
      row.price = 0;
      row.amount = 0;
      this.activeItemRowIndex = null;
      this.calculateTotals();
      this.cdr.markForCheck();
      return;
    }

    const chosen = this.catalogLineItems.find((li) => li.id === selectedId);
    if (!chosen) {
      return;
    }

    row.lineItemId = chosen.id;
    row.itemCode = chosen.itemCode || '';
    row.itemName = chosen.name;
    row.description = chosen.description;
    row.quantity = Math.max(1, Number(chosen.quantity) || 1);
    row.price = Math.max(0, Number(chosen.unitAmount) || 0);

    if (chosen.accountCode) {
      if (!this.accounts.some((acc) => acc.code === chosen.accountCode)) {
        this.accounts = [
          ...this.accounts,
          {
            code: chosen.accountCode,
            name: chosen.accountName
              ? `${chosen.accountName} (${chosen.accountCode})`
              : `${chosen.accountCode}`,
          },
        ];
      }
      row.account = chosen.accountCode;
    }

    this.activeItemRowIndex = null;
    this.onItemChange(row);
    this.cdr.markForCheck();
  }

  deleteLineItem(index: number): void {
    if (this.lineItems.length > 1) {
      this.lineItems = this.lineItems.filter((_, i) => i !== index);
      this.calculateTotals();
    } else {
      this.messageService.add({
        severity: 'warn',
        summary: 'Warning',
        detail: 'Invoice must have at least one line item.',
        life: 3000
      });
    }
  }

  onItemChange(item: InvoiceLineItem): void {
    item.amount = (item.quantity || 0) * (item.price || 0);
    this.calculateTotals();
  }

  calculateTotals(): void {
    const amountType = this.invoiceForm.get('lineAmountTypes')?.value;
    let runningSubTotal = 0;
    let runningTaxTotal = 0;

    this.lineItems.forEach(item => {
      const lineTotal = (item.quantity || 0) * (item.price || 0);
      item.amount = lineTotal;

      if (amountType === 'EXCLUSIVE') {
        runningSubTotal += lineTotal;
        runningTaxTotal += lineTotal * ((item.taxRate || 0) / 100);
      } else if (amountType === 'INCLUSIVE') {
        const taxFactor = (item.taxRate || 0) / (100 + (item.taxRate || 0));
        const lineTax = lineTotal * taxFactor;
        runningSubTotal += (lineTotal - lineTax);
        runningTaxTotal += lineTax;
      } else {
        runningSubTotal += lineTotal;
      }
    });

    this.subTotal = runningSubTotal;
    this.totalTax = runningTaxTotal;
    this.grandTotal = runningSubTotal + (amountType === 'NO_TAX' ? 0 : runningTaxTotal);
  }

  saveInvoice(status: string): void {
    if (this.contactTypeMismatchError) {
      this.messageService.add({
        severity: 'error',
        summary: 'Invalid Contact / Invoice Type',
        detail: this.contactTypeMismatchError,
        life: 4000
      });
      return;
    }

    let invoiceNumberVal = this.invoiceForm.get('invoiceNumber')?.value?.trim();

    if (this.isCurrentTypeSupplierInvoice) {
      if (!invoiceNumberVal) {
        this.invoiceForm.get('invoiceNumber')?.markAsTouched();
        this.messageService.add({
          severity: 'error',
          summary: 'Validation Error',
          detail: 'Invoice number is required for supplier invoices.',
          life: 3000
        });
        return;
      }
      if (invoiceNumberVal.length > 13) {
        this.invoiceForm.get('invoiceNumber')?.markAsTouched();
        this.messageService.add({
          severity: 'error',
          summary: 'Validation Error',
          detail: 'Supplier invoice number cannot exceed 13 characters.',
          life: 3000
        });
        return;
      }
    } else if (this.isCurrentTypeCustomerInvoice) {
      const suffix = this.invoiceForm.get('customerInvoiceSuffix')?.value?.trim();
      if (suffix) {
        if (suffix.length > 9 || !/^[0-9-]+$/.test(suffix)) {
          this.invoiceForm.get('customerInvoiceSuffix')?.markAsTouched();
          this.messageService.add({
            severity: 'error',
            summary: 'Validation Error',
            detail: 'Customer invoice number cannot exceed 13 characters total (max 9 characters after INV-).',
            life: 3000
          });
          return;
        }
        invoiceNumberVal = `INV-${suffix}`;
      } else {
        invoiceNumberVal = null;
      }

      if (this.customerInvoiceExistsError) {
        this.invoiceForm.get('customerInvoiceSuffix')?.markAsTouched();
        this.messageService.add({
          severity: 'error',
          summary: 'Validation Error',
          detail: this.customerInvoiceExistsError,
          life: 3000
        });
        return;
      }
    }

    const dateVal = this.invoiceForm.get('date')?.value;
    const dueDateVal = this.invoiceForm.get('dueDate')?.value;
    if (dateVal && dueDateVal) {
      const dIssue = new Date(dateVal);
      const dDue = new Date(dueDateVal);
      dIssue.setHours(0, 0, 0, 0);
      dDue.setHours(0, 0, 0, 0);
      if (dDue.getTime() < dIssue.getTime()) {
        this.invoiceForm.get('dueDate')?.markAsTouched();
        this.messageService.add({
          severity: 'error',
          summary: 'Validation Error',
          detail: 'Due date cannot be earlier than issue date.',
          life: 3000
        });
        return;
      }
    }

    if (this.invoiceForm.invalid) {
      this.invoiceForm.markAllAsTouched();
      this.messageService.add({ severity: 'error', summary: 'Validation Error', detail: 'Please fill in all required fields.', life: 3000 });
      return;
    }

    if (this.lineItems.some(item => !item.lineItemId)) {
      this.messageService.add({
        severity: 'error',
        summary: 'Line Item Required',
        detail: 'Please select a predefined item from the Item dropdown for every invoice row.',
        life: 3500
      });
      return;
    }

    const formatDate = (d: any): string => {
      if (!d) return '';
      const dateObj = d instanceof Date ? d : new Date(d);
      if (isNaN(dateObj.getTime())) return '';
      const year = dateObj.getFullYear();
      const month = String(dateObj.getMonth() + 1).padStart(2, '0');
      const day = String(dateObj.getDate()).padStart(2, '0');
      return `${year}-${month}-${day}`;
    };

    const requestPayload = {
      invoiceType: this.invoiceForm.get('type')?.value,
      contact: this.invoiceForm.get('contact')?.value,
      lineAmountType: this.invoiceForm.get('lineAmountTypes')?.value || 'EXCLUSIVE',
      date: formatDate(this.invoiceForm.get('date')?.value),
      dueDate: formatDate(this.invoiceForm.get('dueDate')?.value),
      status: status,
      taxEligible: true,
      reference: this.invoiceForm.get('reference')?.value?.trim() || '',
      note: this.invoiceForm.get('note')?.value?.trim() || null,
      logoMode: this.logoMode,
      customLogo: this.logoMode === 'CUSTOM' ? this.customLogoDataUrl : null,
      invoiceNumber: invoiceNumberVal || null,
      lineItems: this.lineItems.map(item => ({
        lineItemId: item.lineItemId,
        description: (item.description || item.itemName || 'Invoice Item').trim(),
        quantity: Math.max(1, Number(item.quantity) || 1),
        unitAmount: Number(item.price) || 0,
        accountCode: item.account || '400',
        overrideTaxType: null,
        discountRate: 0
      }))
    };

    this.isSubmitting = true;
    this.invoiceService.createInvoice(requestPayload).subscribe({
      next: (res: any) => {
        this.isSubmitting = false;
        this.messageService.add({
          severity: 'success',
          summary: 'Success',
          detail: res.message || 'Invoice created successfully',
          life: 3000
        });
        setTimeout(() => {
          this.router.navigate(['/main/invoice']);
        }, 800);
      },
      error: (err: any) => {
        this.isSubmitting = false;
        const msg = err.error?.message || err.message || 'Failed to create invoice';
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: msg,
          life: 4000
        });
        this.cdr.markForCheck();
      }
    });
  }

  buildPreviewData(): InvoicePreviewData {
    const contact = this.getSelectedContact();
    const detail =
      this.selectedContactDetail && contact && this.selectedContactDetail.contactId === contact.id
        ? this.selectedContactDetail
        : null;
    const invType = this.getSelectedInvoiceType();

    let invoiceNumberVal = this.invoiceForm.get('invoiceNumber')?.value?.trim();
    if (this.isCurrentTypeCustomerInvoice) {
      const suffix = this.invoiceForm.get('customerInvoiceSuffix')?.value?.trim();
      if (suffix) {
        invoiceNumberVal = `INV-${suffix}`;
      } else if (!invoiceNumberVal) {
        invoiceNumberVal = 'INV-2026-DRAFT';
      }
    } else {
      if (!invoiceNumberVal) {
        invoiceNumberVal = 'SUPP-DRAFT';
      }
    }

    const firstOrgAddr = this.currentOrg?.address?.addresses?.[0];
    const formattedOrgAddress = firstOrgAddr
      ? [
          ...(firstOrgAddr.addresses || []),
          firstOrgAddr.city,
          firstOrgAddr.postalCode,
          firstOrgAddr.country,
        ]
          .filter((p) => p && String(p).trim())
          .join(', ')
      : undefined;

    const orgDisplayName =
      this.currentOrg?.names?.displayName?.trim() ||
      this.currentOrg?.names?.legalName?.trim() ||
      'Current Organization';

    return {
      invoiceNumber: invoiceNumberVal,
      organizationName: orgDisplayName,
      organizationLegalName: this.currentOrg?.names?.legalName?.trim() || undefined,
      organizationEmail: this.currentOrg?.address?.email || undefined,
      organizationWebsite: this.currentOrg?.website?.trim() || undefined,
      organizationAddress: formattedOrgAddress,
      type: this.isCurrentTypeSupplierInvoice ? 'SUPPLIER_INVOICE' : 'CUSTOMER_INVOICE',
      typeName: invType?.name || (this.isCurrentTypeSupplierInvoice ? 'Supplier Invoice (Bills)' : 'Customer Invoice (Sales)'),
      contactName: detail?.name || contact?.name || 'Selected Contact',
      contactFirstName: detail?.firstName || undefined,
      contactLastName: detail?.lastName || undefined,
      contactEmail: detail?.emailAddress || contact?.emailAddress || undefined,
      contactAccountNumber: detail?.accountNumber || contact?.accountNumber,
      contactTypeInitials: contact?.typeInitials,
      date: this.invoiceForm.get('date')?.value || new Date(),
      dueDate: this.invoiceForm.get('dueDate')?.value || new Date(),
      lineAmountTypes: this.invoiceForm.get('lineAmountTypes')?.value || 'EXCLUSIVE',
      status: 'DRAFT',
      reference: this.invoiceForm.get('reference')?.value || '',
      currencySymbol: '$',
      lineItems: this.lineItems
        .filter(item => !!item.lineItemId)
        .map(item => ({
          item: item.itemName || item.itemCode || 'Service / Product',
          description: item.description || '',
          account: item.account || '—',
          quantity: item.quantity || 1,
          price: item.price || 0,
          taxRate: item.taxRate || 0,
          amount: item.amount || 0
        })),
      subTotal: this.subTotal,
      totalTax: this.totalTax,
      grandTotal: this.grandTotal,
      notes: this.invoiceForm.get('note')?.value?.trim() || 'Payment is due according to agreed terms. Please quote invoice number upon remittance.',
      logoMode: this.logoMode,
      customLogo: this.logoMode === 'CUSTOM' ? this.customLogoDataUrl : null,
      organizationLogoUrl: this.orgProfileLogoUrl
    };
  }

  get livePreviewData(): InvoicePreviewData {
    return this.buildPreviewData();
  }

  onPreview(): void {
    const previewData = this.buildPreviewData();
    this.router.navigate(['/main/invoice/preview'], {
      state: { invoiceData: previewData }
    });
  }
}
