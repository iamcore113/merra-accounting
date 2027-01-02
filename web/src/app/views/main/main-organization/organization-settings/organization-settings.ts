import { Component, OnInit, ViewEncapsulation, inject, signal, ChangeDetectorRef } from '@angular/core';
import { FormBuilder, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { CommonModule, DatePipe, TitleCasePipe } from '@angular/common';
import { Router, ActivatedRoute, RouterModule } from '@angular/router';
import { ToggleSwitchModule } from 'primeng/toggleswitch';
import { SelectModule } from 'primeng/select';
import { InputTextModule } from 'primeng/inputtext';
import { TextareaModule } from 'primeng/textarea';
import { ButtonModule } from 'primeng/button';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { TooltipModule } from 'primeng/tooltip';
import { DialogModule } from 'primeng/dialog';
import { DrawerModule } from 'primeng/drawer';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogService } from 'primeng/dynamicdialog';
import { MessageService } from 'primeng/api';

import { Dialog, DialogData } from '../../../../shared/components/dialog/dialog';
import { PaymentTermsReminder } from '../../../../shared/components/payment-terms-reminder/payment-terms-reminder';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { NetworkKeyService } from '../../../../shared/services/network-key-service';
import { InvitationService } from '../../../../shared/services/invitation-service';
import { InvoiceReminderService } from '../../../../shared/services/invoice-reminder-service';
import { UserService } from '../../../../shared/services/user-service';
import { UtilityService } from '../../../../shared/services/utility-service';
import { LocalStorageService } from '../../../../shared/services/local-storage-service';
import {
  CurrentOrganizationResponse,
  OrganizationMetaDataResponse,
  OrganizationTypesMetaData,
  CurrentOrganizationResponseNames,
  CurrentOrganizationResponseType,
  CurrentOrganizationResponseContact,
  CurrentOrganizationResponseFinancialYear,
  CurrentOrganizationResponseContactAddress,
  CurrentOrganizationResponseExternalLink,
  OrganizationMemberResponse,
  PaymentTermRule,
  PaymentTerms,
  PaymentTermTypes,
  PrincipalDetailsResponse
} from '../../../../shared/models/organization';
import {
  PAYMENT_TERM_TYPE_OPTIONS,
  calculateDueDateFromTerm,
  formatPaymentTermSummary,
  formatPreviewDate,
  getDayBoundsForType,
  getPaymentTermTypeOption,
  validatePaymentTermRule
} from '../../../../shared/utils/payment-terms.util';
import { NetworkKeyResponse } from '../../../../shared/models/network-key';
import { InvitationResponse, ORGANIZATION_INVITATION_ROLES } from '../../../../shared/models/invitation';
import { InvoiceReminderContactResponse, InvoiceReminderSettingsResponse } from '../../../../shared/models/invoice-reminders';
import { Config } from '../../../../shared/models/api_response';

export type SettingsCategory = 'details' | 'finances' | 'connected-sites' | 'network-keys' | 'invoice-reminders';
export type ExternalPlatformType = 'FACEBOOK' | 'X' | 'INSTAGRAM' | 'LINKEDIN';

export interface ExternalLinkItem {
  id: string;
  platform: ExternalPlatformType;
  url: string;
  label?: string;
}

export interface SocialPlatformOption {
  label: string;
  value: ExternalPlatformType;
  placeholder: string;
  handleHint: string;
}

@Component({
  selector: 'app-organization-settings',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    ToggleSwitchModule,
    SelectModule,
    InputTextModule,
    TextareaModule,
    ButtonModule,
    ProgressSpinnerModule,
    TooltipModule,
    DialogModule,
    DrawerModule,
    TagModule,
    SkeletonModule,
    FormsModule,
    ReactiveFormsModule,
    DatePipe,
    TitleCasePipe,
    PaymentTermsReminder
  ],
  templateUrl: './organization-settings.html',
  styleUrl: './organization-settings.scss',
  encapsulation: ViewEncapsulation.None
})
export class OrganizationSettings implements OnInit {
  public organizationService = inject(OrganizationService);
  private readonly networkKeyService = inject(NetworkKeyService);
  private readonly invitationService = inject(InvitationService);
  private readonly invoiceReminderService = inject(InvoiceReminderService);
  private readonly userService = inject(UserService);
  private readonly utilityService = inject(UtilityService);
  private readonly localStorage = inject(LocalStorageService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly dialogService = inject(DialogService);
  private readonly messageService = inject(MessageService);
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);

  // Active Category State
  activeCategory = signal<SettingsCategory>('details');

  currentOrganization: CurrentOrganizationResponse | undefined;
  public organizationTypesMetadata: OrganizationTypesMetaData[] = [];
  public availableAddressTypes: { id: string; name: string }[] = [];
  public isLoadingOrganizationTypes = false;
  public isLoadingOrganization = false;
  public countries: any[] = [];
  public isLoadingCountries = false;

  // Addresses
  addresses: CurrentOrganizationResponseContactAddress[] = [];
  showAddressDialog = false;
  editingAddressIndex: number | null = null;
  isSavingAddress = signal(false);
  showDeleteAddressDialog = false;
  addressIndexToDelete: number | null = null;
  isDeletingAddress = signal(false);

  addressForm: FormGroup = this.fb.group({
    type: ['STREET', Validators.required],
    addressLine1: ['', Validators.required],
    addressLine2: [''],
    city: ['', Validators.required],
    postalCode: ['', Validators.required],
    country: ['', Validators.required]
  });

  // Organization Form
  organizationForm: FormGroup = this.fb.group({
    organizationId: [{ value: '', disabled: true }],
    organizationType: this.fb.group({
      typeId: ['', Validators.required],
      name: ['', Validators.required]
    }),
    names: this.fb.group({
      displayName: ['', Validators.required],
      legalName: ['', Validators.required],
      description: ['']
    }),
    address: this.fb.group({
      email: ['', [Validators.required, Validators.email]],
      country: ['', Validators.required],
      currency: ['', Validators.required],
      timeZone: ['', Validators.required]
    }),
    website: [''],
    createdDate: [{ value: '', disabled: true }],
    status: [{ value: '', disabled: true }],
    financialYear: this.fb.group({
      yearEndDay: ['', [Validators.required, Validators.min(1), Validators.max(31)]],
      yearEndMonth: ['', [Validators.required, Validators.min(1), Validators.max(12)]]
    })
  });

  // Updating signals
  isUpdatingNames = signal(false);
  isUpdatingDescription = signal(false);
  isUpdatingOrganizationType = signal(false);
  isUpdatingContact = signal(false);
  isUpdatingWebsite = signal(false);
  isUpdatingRegional = signal(false);
  isUpdatingFinancialYear = signal(false);
  isUpdatingPaymentTerms = signal(false);
  isUpdatingExternalLinks = signal(false);

  // Original snapshot for change detection
  private originalNames: { displayName: string; legalName: string } | null = null;
  private originalDescription: string | null = null;
  private originalOrganizationTypeId: string | null = null;
  private originalEmail: string | null = null;
  private originalWebsite: string | null = null;
  private originalCountry: string | null = null;
  private originalTimeZone: string | null = null;
  private originalFinancialYear: { yearEndDay: string; yearEndMonth: string } | null = null;

  isOrganizationActive = true;

  // Payment Terms state (Bills & Sales)
  readonly paymentTermTypeOptions = PAYMENT_TERM_TYPE_OPTIONS;
  billsTermType: PaymentTermTypes | null = null;
  billsTermDay: number | null = null;
  salesTermType: PaymentTermTypes | null = null;
  salesTermDay: number | null = null;
  private originalBillsTermType: PaymentTermTypes | null = null;
  private originalBillsTermDay: number | null = null;
  private originalSalesTermType: PaymentTermTypes | null = null;
  private originalSalesTermDay: number | null = null;

  // External Links state (strictly Facebook, X (Twitter), Instagram, and LinkedIn)
  readonly externalLinkPlatforms: SocialPlatformOption[] = [
    {
      label: 'Facebook',
      value: 'FACEBOOK',
      placeholder: 'https://www.facebook.com/your-organization',
      handleHint: 'Official Facebook Page URL'
    },
    {
      label: 'X (Twitter)',
      value: 'X',
      placeholder: 'https://x.com/your-organization',
      handleHint: 'Official X (Twitter) profile URL'
    },
    {
      label: 'Instagram',
      value: 'INSTAGRAM',
      placeholder: 'https://www.instagram.com/your-organization',
      handleHint: 'Official Instagram profile URL'
    },
    {
      label: 'LinkedIn',
      value: 'LINKEDIN',
      placeholder: 'https://www.linkedin.com/company/your-organization',
      handleHint: 'Official LinkedIn Company Page URL'
    }
  ];

  socialLinksForm: Record<ExternalPlatformType, string> = {
    FACEBOOK: '',
    X: '',
    INSTAGRAM: '',
    LINKEDIN: ''
  };

  private originalSocialLinksForm: Record<ExternalPlatformType, string> = {
    FACEBOOK: '',
    X: '',
    INSTAGRAM: '',
    LINKEDIN: ''
  };

  externalLinks: ExternalLinkItem[] = [];
  newLinkPlatform: ExternalPlatformType = 'LINKEDIN';
  newLinkUrl = '';

  // Network keys state
  networkKeys: NetworkKeyResponse[] = [];
  isLoadingNetworkKeys = false;
  isGeneratingNetworkKey = false;
  isDeletingNetworkKey = false;
  visibleNetworkKeys: Record<string, boolean> = {};
  showCreateNetworkKeyDialog = false;
  newNetworkKeyName = 'Primary Network Key';
  showDeleteNetworkKeyDialog = false;
  selectedNetworkKeyToDelete: NetworkKeyResponse | null = null;

  // Invitations state
  invitations: InvitationResponse[] = [];
  isLoadingInvitations = false;
  isCreatingInvitation = false;
  inviteeEmail = '';
  selectedInvitationRole = 'STANDARD';
  readonly invitationRoles = ORGANIZATION_INVITATION_ROLES;
  lastCreatedInvitation: InvitationResponse | null = null;
  invitationNotice: {
    title: string;
    message: string;
    isAlreadyMember: boolean;
    suggestedEmail?: string;
  } | null = null;

  private readonly knownEmailDomains = [
    'gmail.com',
    'googlemail.com',
    'yahoo.com',
    'yahoo.co.uk',
    'ymail.com',
    'outlook.com',
    'hotmail.com',
    'live.com',
    'msn.com',
    'icloud.com',
    'aol.com',
    'protonmail.com',
    'proton.me',
    'zoho.com',
    'gmx.com',
    'mail.com'
  ];

  private monthAbbreviations = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

  // Invoice Reminders & Member Management state (accessible strictly to ADMINISTRATOR and STANDARD)
  currentUserOrgRole: string | null = null;
  currentUserId: string | null = null;
  currentUserEmail: string | null = null;
  canManageInvoiceReminders = false;
  canManageMembers = false;
  isCheckingReminderPermission = true;
  organizationMembers: OrganizationMemberResponse[] = [];
  isLoadingMembers = false;
  memberSearch = '';
  memberRoleSelections: Record<string, string> = {};
  updatingMemberRoleIds: Record<string, boolean> = {};
  removingMemberIds: Record<string, boolean> = {};
  showRemoveMemberDrawer = false;
  memberToRemove: OrganizationMemberResponse | null = null;
  isRemovingSelectedMember = false;
  isLoadingInvoiceReminders = false;
  isSavingInvoiceReminders = false;
  isLoadingReminderContacts = false;
  togglingContactIds: Record<string, boolean> = {};
  invoiceRemindersEnabled = true;
  invoiceReminderDaysBefore = 3;
  private originalInvoiceRemindersEnabled = true;
  private originalInvoiceReminderDaysBefore = 3;
  reminderCustomerContacts: InvoiceReminderContactResponse[] = [];
  reminderContactSearch = '';

  ngOnInit(): void {
    // Check query params for active category
    const cat = (this.route.snapshot.queryParams['category'] || this.route.snapshot.queryParams['tab']) as SettingsCategory;
    if (cat && ['details', 'finances', 'connected-sites', 'network-keys', 'invoice-reminders'].includes(cat)) {
      this.activeCategory.set(cat);
    }

    this.route.queryParams.subscribe((params) => {
      const qCat = (params['category'] || params['tab']) as SettingsCategory;
      if (qCat && ['details', 'finances', 'connected-sites', 'network-keys', 'invoice-reminders'].includes(qCat)) {
        this.activeCategory.set(qCat);
      }
    });

    this.isLoadingOrganization = true;
    this.loadCountries();
    this.loadOrganizationTypesMetadata();
    this.loadOrganization();
    this.loadNetworkKeys();
    this.loadInvitations();
  }

  selectCategory(cat: SettingsCategory): void {
    this.activeCategory.set(cat);
    this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { category: cat },
      queryParamsHandling: 'merge'
    });
  }

  loadOrganization(): void {
    this.isLoadingOrganization = true;
    this.organizationService.getCurrentOrganization().subscribe({
      next: (response: Config) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalNames = {
            displayName: this.currentOrganization.names.displayName,
            legalName: this.currentOrganization.names.legalName
          };
          this.originalDescription = this.currentOrganization.names.description;
          this.originalOrganizationTypeId = this.currentOrganization.organizationType.typeId;
          this.originalEmail = this.currentOrganization.address.email;
          this.originalWebsite = this.currentOrganization.website || '';
          this.originalCountry = this.currentOrganization.address.country;
          this.originalTimeZone = this.currentOrganization.address.timeZone;
          this.originalFinancialYear = {
            yearEndDay: String(this.currentOrganization.financialYear?.yearEndDay || ''),
            yearEndMonth: String(this.currentOrganization.financialYear?.yearEndMonth || '')
          };

          this.addresses = [...(this.currentOrganization.address?.addresses || [])];
          this.syncExternalLinksFromResponse(this.currentOrganization.externalLinks || []);
          this.syncPaymentTermsFromResponse(this.currentOrganization.paymentTerms);
          this.isOrganizationActive = this.currentOrganization.status === 'ACTIVE_ACCOUNT';
          this.loadCurrentUserRoleAndReminders(this.currentOrganization.organizationId);

          this.organizationForm.patchValue({
            organizationId: this.currentOrganization.organizationId,
            organizationType: {
              typeId: this.currentOrganization.organizationType.typeId,
              name: this.currentOrganization.organizationType.name
            },
            names: {
              displayName: this.currentOrganization.names.displayName,
              legalName: this.currentOrganization.names.legalName,
              description: this.currentOrganization.names.description
            },
            address: {
              email: this.currentOrganization.address.email,
              country: this.currentOrganization.address.country,
              currency: this.currentOrganization.address.currency,
              timeZone: this.currentOrganization.address.timeZone
            },
            website: this.currentOrganization.website,
            createdDate: this.currentOrganization.createdDate,
            status: this.currentOrganization.status,
            financialYear: {
              yearEndDay: this.currentOrganization.financialYear?.yearEndDay,
              yearEndMonth: this.currentOrganization.financialYear?.yearEndMonth
            }
          });
        }
        this.isLoadingOrganization = false;
        this.cdr.markForCheck();
      },
      error: () => {
        this.isLoadingOrganization = false;
        this.cdr.markForCheck();
      }
    });
  }

  private loadCountries(): void {
    this.isLoadingCountries = true;
    this.utilityService.getCountries().subscribe({
      next: (response: Config) => {
        if (response.success && 'data' in response) {
          const countryList = response.data as any[];
          this.countries = countryList
            .map((c) => ({
              name: c.countryName,
              cca2: c.isoAlpha2Code,
              currency: c.code || 'N/A'
            }))
            .sort((a, b) => a.name.localeCompare(b.name));
        }
        this.isLoadingCountries = false;
        this.cdr.markForCheck();
      },
      error: () => {
        this.isLoadingCountries = false;
        this.cdr.markForCheck();
      }
    });
  }

  private loadOrganizationTypesMetadata(): void {
    this.isLoadingOrganizationTypes = true;
    this.organizationService.getOrganizationMetadata().subscribe({
      next: (response: Config) => {
        if (response.success && 'data' in response) {
          const verifiedData = (response as any).data as OrganizationMetaDataResponse;
          this.organizationTypesMetadata = verifiedData?.organizationTypes || [];
          if (verifiedData?.organizationAddressTypes?.length) {
            this.availableAddressTypes = verifiedData.organizationAddressTypes.map((t) => ({
              id: t.id,
              name: t.name
            }));
          } else {
            this.availableAddressTypes = [
              { id: 'STREET', name: 'Street Address' },
              { id: 'POBOX', name: 'Post Office Box' },
              { id: 'BILLING', name: 'Billing Address' },
              { id: 'SHIPPING', name: 'Shipping Address' }
            ];
          }
        }
        this.isLoadingOrganizationTypes = false;
        this.cdr.markForCheck();
      },
      error: () => {
        this.availableAddressTypes = [
          { id: 'STREET', name: 'Street Address' },
          { id: 'POBOX', name: 'Post Office Box' },
          { id: 'BILLING', name: 'Billing Address' },
          { id: 'SHIPPING', name: 'Shipping Address' }
        ];
        this.isLoadingOrganizationTypes = false;
        this.cdr.markForCheck();
      }
    });
  }

  // Change Detection Helpers
  hasNamesChanged(): boolean {
    const names = this.organizationForm.get('names')?.value;
    if (!this.originalNames || !names) return false;
    return (
      names.displayName !== this.originalNames.displayName ||
      names.legalName !== this.originalNames.legalName
    );
  }

  hasDescriptionChanged(): boolean {
    const description = this.organizationForm.get('names.description')?.value ?? '';
    const original = this.originalDescription ?? '';
    return description !== original;
  }

  hasOrganizationTypeChanged(): boolean {
    const typeId = this.organizationForm.get('organizationType.typeId')?.value;
    if (this.originalOrganizationTypeId === null || typeId === undefined) return false;
    return typeId !== this.originalOrganizationTypeId;
  }

  hasContactChanged(): boolean {
    const email = this.organizationForm.get('address.email')?.value;
    return email !== this.originalEmail;
  }

  hasWebsiteChanged(): boolean {
    const website = this.organizationForm.get('website')?.value ?? '';
    const original = this.originalWebsite ?? '';
    return website !== original;
  }

  hasRegionalChanged(): boolean {
    const country = this.organizationForm.get('address.country')?.value;
    const timeZone = this.organizationForm.get('address.timeZone')?.value;
    return country !== this.originalCountry || timeZone !== this.originalTimeZone;
  }

  hasFinancialYearChanged(): boolean {
    const day = this.organizationForm.get('financialYear.yearEndDay')?.value;
    const month = this.organizationForm.get('financialYear.yearEndMonth')?.value;
    if (!this.originalFinancialYear) return false;
    return (
      String(day) !== String(this.originalFinancialYear.yearEndDay) ||
      String(month) !== String(this.originalFinancialYear.yearEndMonth)
    );
  }

  hasPaymentTermsChanged(): boolean {
    return (
      this.billsTermType !== this.originalBillsTermType ||
      this.normalizeNullableNumber(this.billsTermDay) !== this.originalBillsTermDay ||
      this.salesTermType !== this.originalSalesTermType ||
      this.normalizeNullableNumber(this.salesTermDay) !== this.originalSalesTermDay
    );
  }

  private normalizeNullableNumber(value: number | string | null | undefined): number | null {
    if (value === null || value === undefined || String(value).trim() === '') {
      return null;
    }
    const parsed = Number(value);
    return Number.isNaN(parsed) ? null : parsed;
  }

  private syncPaymentTermsFromResponse(terms?: PaymentTerms | null): void {
    this.billsTermType = terms?.bills?.type ?? null;
    this.billsTermDay = terms?.bills?.day ?? null;
    this.salesTermType = terms?.sales?.type ?? null;
    this.salesTermDay = terms?.sales?.day ?? null;

    this.originalBillsTermType = this.billsTermType;
    this.originalBillsTermDay = this.billsTermDay;
    this.originalSalesTermType = this.salesTermType;
    this.originalSalesTermDay = this.salesTermDay;
  }

  get billsDayBounds(): { min: number; max: number } {
    return getDayBoundsForType(this.billsTermType);
  }

  get salesDayBounds(): { min: number; max: number } {
    return getDayBoundsForType(this.salesTermType);
  }

  get billsDayLabel(): string {
    return getPaymentTermTypeOption(this.billsTermType)?.dayLabel || 'Day / Days';
  }

  get salesDayLabel(): string {
    return getPaymentTermTypeOption(this.salesTermType)?.dayLabel || 'Day / Days';
  }

  get billsDayPlaceholder(): string {
    return getPaymentTermTypeOption(this.billsTermType)?.dayPlaceholder || 'e.g. 14';
  }

  get salesDayPlaceholder(): string {
    return getPaymentTermTypeOption(this.salesTermType)?.dayPlaceholder || 'e.g. 20';
  }

  get billsPaymentTermError(): string | null {
    return validatePaymentTermRule(this.billsTermDay, this.billsTermType, 'Bills');
  }

  get salesPaymentTermError(): string | null {
    return validatePaymentTermRule(this.salesTermDay, this.salesTermType, 'Sales');
  }

  get isPaymentTermsValid(): boolean {
    return !this.billsPaymentTermError && !this.salesPaymentTermError;
  }

  private buildPaymentTermRule(day: number | null, type: PaymentTermTypes | null): PaymentTermRule | null {
    const normalizedDay = this.normalizeNullableNumber(day);
    if (!type || normalizedDay === null) {
      return null;
    }
    return { day: Math.trunc(normalizedDay), type };
  }

  get billsTermSummary(): string {
    const rule = this.buildPaymentTermRule(this.billsTermDay, this.billsTermType);
    return formatPaymentTermSummary(rule, 'bills');
  }

  get salesTermSummary(): string {
    const rule = this.buildPaymentTermRule(this.salesTermDay, this.salesTermType);
    return formatPaymentTermSummary(rule, 'sales');
  }

  get billsExampleDueDate(): string {
    if (this.billsPaymentTermError) return '—';
    const rule = this.buildPaymentTermRule(this.billsTermDay, this.billsTermType);
    return formatPreviewDate(calculateDueDateFromTerm(new Date(), rule));
  }

  get salesExampleDueDate(): string {
    if (this.salesPaymentTermError) return '—';
    const rule = this.buildPaymentTermRule(this.salesTermDay, this.salesTermType);
    return formatPreviewDate(calculateDueDateFromTerm(new Date(), rule));
  }

  get todayPreviewDate(): string {
    return formatPreviewDate(new Date());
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

  clearBillsPaymentTerm(): void {
    this.billsTermType = null;
    this.billsTermDay = null;
  }

  clearSalesPaymentTerm(): void {
    this.salesTermType = null;
    this.salesTermDay = null;
  }

  getOrganizationTypeName(): string {
    const typeId = this.organizationForm.get('organizationType.typeId')?.value;
    if (!typeId || !this.organizationTypesMetadata) return 'Not set';
    const type = this.organizationTypesMetadata.find((t) => t.id === typeId);
    return type?.name || 'Unknown';
  }

  getFinancialYearEndDisplay(): string {
    const yearEndMonth = this.organizationForm.get('financialYear.yearEndMonth')?.value;
    const yearEndDay = this.organizationForm.get('financialYear.yearEndDay')?.value;

    if (!yearEndMonth || !yearEndDay) {
      return '—';
    }

    const monthIndex = parseInt(yearEndMonth, 10) - 1;
    const monthAbbr = this.monthAbbreviations[monthIndex] || `Month ${yearEndMonth}`;
    return `${monthAbbr}. ${yearEndDay}`;
  }

  getCountryDisplay(): string {
    const code = this.organizationForm.get('address.country')?.value;
    if (!code) return '—';
    const found = this.countries.find(
      (c) => c.cca2?.toLowerCase() === code.toLowerCase()
    );
    return found ? `${found.name} (${found.cca2})` : code;
  }

  copyDisplayNameToLegalName(): void {
    const displayName = this.organizationForm.get('names.displayName')?.value;
    if (displayName) {
      this.organizationForm.get('names.legalName')?.setValue(displayName);
    }
  }

  openNameDifferenceDialog(): void {
    const data: DialogData = {
      title: 'Display Name vs Legal Name',
      messages: [
        'Display Name is the public brand name shown across navigation, customer dashboards, and communication headers.',
        'Legal Name is the officially registered corporate name used for government compliance, tax reporting, and formal contracts.'
      ],
      confirmLabel: 'Understood',
      hideCancel: true
    };
    this.dialogService.open(Dialog, { data, header: 'Display Name vs Legal Name', width: '460px' });
  }

  confirmDisableOrganization(checked: boolean): void {
    if (!checked) {
      const data: DialogData = {
        title: 'Deactivate Organization?',
        messages: [
          'Deactivating this organization will mark it as <strong>inactive</strong>. All linked operations, invoicing actions, and active network connections will be suspended.',
          'You may reactivate this organization at any time by toggling this setting back on.'
        ],
        icon: 'warning',
        isHtml: true,
        confirmLabel: 'Deactivate',
        confirmColor: 'warn'
      };
      const ref = this.dialogService.open(Dialog, {
        data,
        width: '460px',
        header: 'Deactivate Organization?'
      });
      ref?.onClose.subscribe((confirmed: boolean) => {
        if (confirmed) {
          this.isOrganizationActive = false;
          this.messageService.add({
            severity: 'warn',
            summary: 'Organization Deactivated',
            detail: 'Organization status updated to inactive'
          });
        } else {
          this.isOrganizationActive = true;
        }
        this.cdr.markForCheck();
      });
    } else {
      this.isOrganizationActive = true;
      this.messageService.add({
        severity: 'success',
        summary: 'Organization Activated',
        detail: 'Organization is now active'
      });
    }
  }

  // --- Category 1: Updates ---
  updateOrganizationNames(): void {
    if (!this.currentOrganization) return;
    this.isUpdatingNames.set(true);

    const formValue = this.organizationForm.value;
    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      names: formValue.names as CurrentOrganizationResponseNames,
      address: {
        ...(formValue.address as CurrentOrganizationResponseContact),
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalNames = {
            displayName: this.currentOrganization.names.displayName,
            legalName: this.currentOrganization.names.legalName
          };
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Organization names updated successfully',
            life: 3000
          });
        }
        this.isUpdatingNames.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err.error?.message || 'Could not update names',
          life: 4000
        });
        this.isUpdatingNames.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  updateOrganizationType(): void {
    if (!this.currentOrganization) return;
    this.isUpdatingOrganizationType.set(true);

    const formValue = this.organizationForm.value;
    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      organizationType: formValue.organizationType as CurrentOrganizationResponseType,
      address: {
        ...(formValue.address as CurrentOrganizationResponseContact),
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalOrganizationTypeId = this.currentOrganization.organizationType.typeId;
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Organization type updated successfully',
            life: 3000
          });
        }
        this.isUpdatingOrganizationType.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err.error?.message || 'Could not update organization type',
          life: 4000
        });
        this.isUpdatingOrganizationType.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  updateDescription(): void {
    if (!this.currentOrganization) return;
    this.isUpdatingDescription.set(true);

    const formValue = this.organizationForm.value;
    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      names: {
        displayName: this.currentOrganization.names.displayName,
        legalName: this.currentOrganization.names.legalName,
        description: formValue.names.description
      } as CurrentOrganizationResponseNames,
      address: {
        ...(formValue.address as CurrentOrganizationResponseContact),
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalDescription = this.currentOrganization.names.description;
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Organization description saved',
            life: 3000
          });
        }
        this.isUpdatingDescription.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err.error?.message || 'Could not update description',
          life: 4000
        });
        this.isUpdatingDescription.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  updateContactEmail(): void {
    if (!this.currentOrganization || this.organizationForm.get('address.email')?.invalid) return;
    this.isUpdatingContact.set(true);

    const email = this.organizationForm.get('address.email')?.value;
    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      address: {
        ...this.currentOrganization.address,
        email,
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalEmail = this.currentOrganization.address.email;
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Official email address updated',
            life: 3000
          });
        }
        this.isUpdatingContact.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err.error?.message || 'Could not update email',
          life: 4000
        });
        this.isUpdatingContact.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  // --- Address Management ---
  openAddAddressDialog(): void {
    this.editingAddressIndex = null;
    const defaultCountry = this.organizationForm.get('address.country')?.value || 'US';
    this.addressForm.reset({
      type: this.availableAddressTypes[0]?.name || 'STREET',
      addressLine1: '',
      addressLine2: '',
      city: '',
      postalCode: '',
      country: defaultCountry
    });
    this.showAddressDialog = true;
  }

  openEditAddressDialog(index: number): void {
    const addr = this.addresses[index];
    if (!addr) return;
    this.editingAddressIndex = index;
    this.addressForm.reset({
      type: addr.type || 'STREET',
      addressLine1: addr.addresses?.[0] || '',
      addressLine2: addr.addresses?.[1] || '',
      city: addr.city || '',
      postalCode: addr.postalCode || '',
      country: addr.country || this.organizationForm.get('address.country')?.value || ''
    });
    this.showAddressDialog = true;
  }

  closeAddressDialog(): void {
    this.showAddressDialog = false;
    this.editingAddressIndex = null;
  }

  saveAddress(): void {
    if (this.addressForm.invalid || !this.currentOrganization) {
      this.addressForm.markAllAsTouched();
      return;
    }

    this.isSavingAddress.set(true);
    const val = this.addressForm.value;
    const addressLines: string[] = [val.addressLine1.trim()];
    if (val.addressLine2 && val.addressLine2.trim()) {
      addressLines.push(val.addressLine2.trim());
    }

    const updatedAddress: CurrentOrganizationResponseContactAddress = {
      type: val.type,
      addresses: addressLines,
      city: val.city.trim(),
      postalCode: val.postalCode.trim(),
      country: val.country
    };

    let newAddresses: CurrentOrganizationResponseContactAddress[];
    if (this.editingAddressIndex !== null) {
      newAddresses = [...this.addresses];
      newAddresses[this.editingAddressIndex] = updatedAddress;
    } else {
      newAddresses = [...this.addresses, updatedAddress];
    }

    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      address: {
        ...this.currentOrganization.address,
        addresses: newAddresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.addresses = [...(this.currentOrganization.address?.addresses || [])];
          this.messageService.add({
            severity: 'success',
            summary: 'Address Saved',
            detail: this.editingAddressIndex !== null ? 'Address updated successfully' : 'New address added',
            life: 3000
          });
          this.closeAddressDialog();
        }
        this.isSavingAddress.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: err.error?.message || 'Failed to save address',
          life: 4000
        });
        this.isSavingAddress.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  openDeleteAddressDialog(index: number): void {
    this.addressIndexToDelete = index;
    this.showDeleteAddressDialog = true;
  }

  closeDeleteAddressDialog(): void {
    this.showDeleteAddressDialog = false;
    this.addressIndexToDelete = null;
  }

  confirmDeleteAddress(): void {
    if (this.addressIndexToDelete === null || !this.currentOrganization) return;
    this.isDeletingAddress.set(true);

    const newAddresses = this.addresses.filter((_, idx) => idx !== this.addressIndexToDelete);
    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      address: {
        ...this.currentOrganization.address,
        addresses: newAddresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.addresses = [...(this.currentOrganization.address?.addresses || [])];
          this.messageService.add({
            severity: 'success',
            summary: 'Deleted',
            detail: 'Address removed successfully',
            life: 3000
          });
          this.closeDeleteAddressDialog();
        }
        this.isDeletingAddress.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: err.error?.message || 'Failed to remove address',
          life: 4000
        });
        this.isDeletingAddress.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  getAddressTypeIcon(type: string): string {
    const t = (type || '').toUpperCase();
    if (t.includes('BILLING')) return 'pi-receipt';
    if (t.includes('SHIPPING') || t.includes('DELIVERY')) return 'pi-truck';
    if (t.includes('POBOX') || t.includes('POST')) return 'pi-inbox';
    if (t.includes('STREET') || t.includes('PHYSICAL')) return 'pi-building';
    return 'pi-map-marker';
  }

  getAddressCountryName(countryCode: string): string {
    if (!countryCode) return '';
    const found = this.countries.find(
      (c) => c.cca2?.toLowerCase() === countryCode.toLowerCase()
    );
    return found ? found.name : countryCode;
  }

  // --- Category 2: Manage finances ---
  updateFinancialYear(): void {
    if (!this.currentOrganization) return;
    this.isUpdatingFinancialYear.set(true);

    const day = this.organizationForm.get('financialYear.yearEndDay')?.value;
    const month = this.organizationForm.get('financialYear.yearEndMonth')?.value;

    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      financialYear: {
        yearEndDay: String(day),
        yearEndMonth: String(month)
      },
      address: {
        ...this.currentOrganization.address,
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalFinancialYear = {
            yearEndDay: this.currentOrganization.financialYear.yearEndDay,
            yearEndMonth: this.currentOrganization.financialYear.yearEndMonth
          };
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Financial year settings updated',
            life: 3000
          });
        }
        this.isUpdatingFinancialYear.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: err.error?.message || 'Failed to update financial year',
          life: 4000
        });
        this.isUpdatingFinancialYear.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  updateRegionalSettings(): void {
    if (!this.currentOrganization) return;
    this.isUpdatingRegional.set(true);

    const country = this.organizationForm.get('address.country')?.value;
    const timeZone = this.organizationForm.get('address.timeZone')?.value;

    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      address: {
        ...this.currentOrganization.address,
        country,
        timeZone,
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalCountry = this.currentOrganization.address.country;
          this.originalTimeZone = this.currentOrganization.address.timeZone;
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Regional country and timezone updated',
            life: 3000
          });
        }
        this.isUpdatingRegional.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: err.error?.message || 'Failed to update regional settings',
          life: 4000
        });
        this.isUpdatingRegional.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  updatePaymentTerms(): void {
    if (!this.currentOrganization || !this.isPaymentTermsValid) {
      return;
    }

    const payload: PaymentTerms = {
      bills: this.buildPaymentTermRule(this.billsTermDay, this.billsTermType),
      sales: this.buildPaymentTermRule(this.salesTermDay, this.salesTermType)
    };

    this.isUpdatingPaymentTerms.set(true);
    this.organizationService.updatePaymentTerms(payload).subscribe({
      next: (res: Config) => {
        if (res.success && 'data' in res) {
          const saved = res.data as PaymentTerms;
          this.currentOrganization = {
            ...this.currentOrganization!,
            paymentTerms: saved
          };
          this.syncPaymentTermsFromResponse(saved);
          this.messageService.add({
            severity: 'success',
            summary: 'Payment Terms Saved',
            detail: 'Default Bills and Sales payment terms updated successfully.',
            life: 3000
          });
        }
        this.isUpdatingPaymentTerms.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err.error?.message || 'Failed to update default payment terms',
          life: 4000
        });
        this.isUpdatingPaymentTerms.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  // --- Category 3: Connected sites ---
  updateWebsite(): void {
    if (!this.currentOrganization) return;
    this.isUpdatingWebsite.set(true);

    const website = this.organizationForm.get('website')?.value;
    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      website,
      address: {
        ...this.currentOrganization.address,
        addresses: this.addresses
      }
    };

    this.organizationService.updateCurrentOrganization(request).subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.originalWebsite = this.currentOrganization.website;
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'Official website URL updated',
            life: 3000
          });
        }
        this.isUpdatingWebsite.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: err.error?.message || 'Failed to update website',
          life: 4000
        });
        this.isUpdatingWebsite.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  getSafeUrl(url?: string): string {
    if (!url) return '#';
    const trimmed = url.trim();
    if (!trimmed) return '#';
    if (!trimmed.startsWith('http://') && !trimmed.startsWith('https://')) {
      return `https://${trimmed}`;
    }
    return trimmed;
  }

  normalizePlatformType(rawType?: string): ExternalPlatformType | null {
    const upper = (rawType || '').trim().toUpperCase();
    if (upper === 'FACEBOOK') return 'FACEBOOK';
    if (upper === 'X' || upper === 'TWITTER') return 'X';
    if (upper === 'INSTAGRAM') return 'INSTAGRAM';
    if (upper === 'LINKEDIN') return 'LINKEDIN';
    return null;
  }

  private syncExternalLinksFromResponse(links?: CurrentOrganizationResponseExternalLink[]): void {
    const nextForm: Record<ExternalPlatformType, string> = {
      FACEBOOK: '',
      X: '',
      INSTAGRAM: '',
      LINKEDIN: ''
    };

    for (const item of links || []) {
      const normalized = this.normalizePlatformType(item?.linkType);
      if (normalized && item?.url?.trim()) {
        nextForm[normalized] = item.url.trim();
      }
    }

    this.socialLinksForm = { ...nextForm };
    this.originalSocialLinksForm = { ...nextForm };
    this.rebuildExternalLinksList();
  }

  private rebuildExternalLinksList(): void {
    const list: ExternalLinkItem[] = [];
    for (const p of this.externalLinkPlatforms) {
      const url = (this.socialLinksForm[p.value] || '').trim();
      if (url) {
        list.push({
          id: p.value,
          platform: p.value,
          url: this.getSafeUrl(url),
          label: p.label
        });
      }
    }
    this.externalLinks = list;
  }

  hasExternalLinksChanged(): boolean {
    return this.externalLinkPlatforms.some(
      (p) => (this.socialLinksForm[p.value] || '').trim() !== (this.originalSocialLinksForm[p.value] || '').trim()
    );
  }

  isPlatformConnected(platform: ExternalPlatformType): boolean {
    return !!(this.originalSocialLinksForm[platform] || '').trim();
  }

  getConnectedPlatformsCount(): number {
    return this.externalLinkPlatforms.filter((p) => !!(this.originalSocialLinksForm[p.value] || '').trim()).length;
  }

  addExternalLink(): void {
    const url = this.newLinkUrl.trim();
    if (!url) {
      this.messageService.add({
        severity: 'warn',
        summary: 'URL Required',
        detail: 'Please enter a valid profile URL'
      });
      return;
    }

    const platform = this.normalizePlatformType(this.newLinkPlatform) || 'LINKEDIN';
    this.socialLinksForm[platform] = this.getSafeUrl(url);
    this.rebuildExternalLinksList();
    this.newLinkUrl = '';
    this.saveExternalLinks();
  }

  removeExternalLink(index: number): void {
    const target = this.externalLinks[index];
    if (!target) return;
    this.clearPlatformLink(target.platform);
  }

  clearPlatformLink(platform: ExternalPlatformType): void {
    const wasSaved = !!(this.originalSocialLinksForm[platform] || '').trim();
    this.socialLinksForm[platform] = '';
    this.rebuildExternalLinksList();
    if (wasSaved) {
      this.saveExternalLinks();
    }
  }

  saveExternalLinks(): void {
    this.rebuildExternalLinksList();
    if (!this.currentOrganization) return;

    this.isUpdatingExternalLinks.set(true);

    const payloadLinks: CurrentOrganizationResponseExternalLink[] = [];
    for (const p of this.externalLinkPlatforms) {
      const raw = (this.socialLinksForm[p.value] || '').trim();
      if (raw) {
        payloadLinks.push({ linkType: p.value, url: this.getSafeUrl(raw) });
      }
    }

    const request: CurrentOrganizationResponse = {
      ...this.currentOrganization,
      address: {
        ...this.currentOrganization.address,
        addresses: this.addresses
      },
      externalLinks: payloadLinks
    };

    const updateObs = this.organizationService.updateCurrentOrganization(request);
    if (!updateObs) {
      this.originalSocialLinksForm = { ...this.socialLinksForm };
      this.isUpdatingExternalLinks.set(false);
      return;
    }

    updateObs.subscribe({
      next: (response) => {
        if (response.success && 'data' in response) {
          this.currentOrganization = response.data as CurrentOrganizationResponse;
          this.syncExternalLinksFromResponse(this.currentOrganization.externalLinks || payloadLinks);
          this.messageService.add({
            severity: 'success',
            summary: 'Updated',
            detail: 'External social profile links updated successfully',
            life: 3000
          });
        }
        this.isUpdatingExternalLinks.set(false);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err.error?.message || 'Failed to update external links',
          life: 4000
        });
        this.isUpdatingExternalLinks.set(false);
        this.cdr.markForCheck();
      }
    });
  }

  getPlatformLabel(platform: string): string {
    const normalized = this.normalizePlatformType(platform);
    const found = this.externalLinkPlatforms.find((p) => p.value === normalized);
    return found?.label || platform;
  }

  // --- Category 4: Organization network keys ---
  loadNetworkKeys(): void {
    this.isLoadingNetworkKeys = true;
    this.networkKeyService.getActiveKeys().subscribe({
      next: (res) => {
        this.isLoadingNetworkKeys = false;
        this.networkKeys = res.success && res.data ? res.data : [];
        this.cdr.markForCheck();
      },
      error: () => {
        this.isLoadingNetworkKeys = false;
        this.networkKeys = [];
        this.cdr.markForCheck();
      }
    });
  }

  openCreateNetworkKeyDialog(): void {
    this.newNetworkKeyName = 'Primary Network Key';
    this.showCreateNetworkKeyDialog = true;
  }

  generateNetworkKey(): void {
    this.isGeneratingNetworkKey = true;
    this.networkKeyService.generateNetworkKey({ name: this.newNetworkKeyName }).subscribe({
      next: (res) => {
        this.isGeneratingNetworkKey = false;
        this.showCreateNetworkKeyDialog = false;
        if (res.success && res.data) {
          this.networkKeys = [res.data, ...this.networkKeys];
          this.messageService.add({
            severity: 'success',
            summary: 'Key Generated',
            detail: 'Merra Network Key has been generated successfully'
          });
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isGeneratingNetworkKey = false;
        this.messageService.add({
          severity: 'error',
          summary: 'Generation Failed',
          detail: err.error?.message || 'Failed to generate network key'
        });
        this.cdr.markForCheck();
      }
    });
  }

  toggleNetworkKeyVisibility(keyId: string): void {
    this.visibleNetworkKeys[keyId] = !this.visibleNetworkKeys[keyId];
  }

  isNetworkKeyVisible(keyId: string): boolean {
    return !!this.visibleNetworkKeys[keyId];
  }

  getMaskedNetworkKey(key: string, isVisible: boolean): string {
    if (isVisible) return key;
    if (key.length <= 16) return '••••••••••••••••';
    return key.slice(0, 9) + '••••••••••••••••' + key.slice(-4);
  }

  copyNetworkKeyToClipboard(key: string): void {
    if (navigator?.clipboard?.writeText) {
      navigator.clipboard.writeText(key).then(() => {
        this.messageService.add({
          severity: 'info',
          summary: 'Copied',
          detail: 'Network Key copied to clipboard',
          life: 2000
        });
      });
    }
  }

  openDeleteNetworkKeyDialog(key: NetworkKeyResponse): void {
    this.selectedNetworkKeyToDelete = key;
    this.showDeleteNetworkKeyDialog = true;
  }

  closeDeleteNetworkKeyDialog(): void {
    this.showDeleteNetworkKeyDialog = false;
    this.selectedNetworkKeyToDelete = null;
  }

  confirmDeleteNetworkKey(): void {
    if (!this.selectedNetworkKeyToDelete) return;
    this.isDeletingNetworkKey = true;
    this.networkKeyService.deleteNetworkKey(this.selectedNetworkKeyToDelete.id).subscribe({
      next: (res) => {
        this.isDeletingNetworkKey = false;
        this.showDeleteNetworkKeyDialog = false;
        if (res.success) {
          this.networkKeys = this.networkKeys.filter(
            (k) => k.id !== this.selectedNetworkKeyToDelete?.id
          );
          this.messageService.add({
            severity: 'success',
            summary: 'Key Revoked',
            detail: 'Merra Network Key has been revoked'
          });
        }
        this.selectedNetworkKeyToDelete = null;
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isDeletingNetworkKey = false;
        this.messageService.add({
          severity: 'error',
          summary: 'Revocation Failed',
          detail: err.error?.message || 'Failed to revoke key'
        });
        this.cdr.markForCheck();
      }
    });
  }

  // Invitations
  loadInvitations(): void {
    this.isLoadingInvitations = true;
    this.invitationService.getInvitations().subscribe({
      next: (res) => {
        this.isLoadingInvitations = false;
        this.invitations = res.success && res.data ? res.data : [];
        this.cdr.markForCheck();
      },
      error: () => {
        this.isLoadingInvitations = false;
        this.invitations = [];
        this.cdr.markForCheck();
      }
    });
  }

  createInvitation(sendEmail: boolean): void {
    const email = this.inviteeEmail.trim().toLowerCase();
    if (!email) {
      this.invitationNotice = {
        title: 'Email Required',
        message: 'Please enter the invitee email address before generating an invitation.',
        isAlreadyMember: false
      };
      this.cdr.markForCheck();
      return;
    }

    const emailValidationError = this.validateInviteeEmailAddress(email);
    if (emailValidationError) {
      this.lastCreatedInvitation = null;
      this.invitationNotice = emailValidationError;
      this.cdr.markForCheck();
      return;
    }

    this.invitationNotice = null;
    this.isCreatingInvitation = true;
    this.invitationService
      .createInvitation({
        inviteeEmail: email,
        role: this.selectedInvitationRole,
        sendEmail
      })
      .subscribe({
        next: (res) => {
          this.isCreatingInvitation = false;
          if (res.success && res.data) {
            this.invitationNotice = null;
            this.lastCreatedInvitation = res.data;
            this.invitations = [res.data, ...this.invitations];
            this.inviteeEmail = '';
            this.messageService.add({
              severity: 'success',
              summary: sendEmail ? 'Invitation Link Sent' : 'Invitation Token Generated',
              detail: res.message || (sendEmail ? 'Invitation email sent.' : 'Token ready to share.')
            });
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isCreatingInvitation = false;
          const msg: string = err?.error?.message || 'Failed to create invitation.';
          const isAlreadyMember = msg.toLowerCase().includes('already a member');
          this.lastCreatedInvitation = null;
          this.invitationNotice = {
            title: isAlreadyMember ? 'Already a Member of This Organization' : 'Cannot Send Invitation',
            message: msg,
            isAlreadyMember
          };
          this.cdr.markForCheck();
        }
      });
  }

  closeInvitationNotice(): void {
    this.invitationNotice = null;
    this.cdr.markForCheck();
  }

  applySuggestedEmail(suggestedEmail: string): void {
    this.inviteeEmail = suggestedEmail;
    this.invitationNotice = null;
    this.cdr.markForCheck();
  }

  private validateInviteeEmailAddress(email: string): {
    title: string;
    message: string;
    isAlreadyMember: boolean;
    suggestedEmail?: string;
  } | null {
    const strictEmailRegex = /^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9-]+(\.[a-zA-Z0-9-]+)*\.[a-zA-Z]{2,24}$/;
    if (!strictEmailRegex.test(email)) {
      return {
        title: 'Invalid Email Format',
        message: `"${email}" is not a valid email address. Please enter a valid email (e.g., colleague@company.com).`,
        isAlreadyMember: false
      };
    }

    const atIdx = email.lastIndexOf('@');
    const localPart = email.substring(0, atIdx);
    const domain = email.substring(atIdx + 1).toLowerCase();

    if (
      localPart.startsWith('.') ||
      localPart.endsWith('.') ||
      localPart.includes('..') ||
      domain.includes('..') ||
      domain.startsWith('-') ||
      domain.endsWith('-')
    ) {
      return {
        title: 'Invalid Email Format',
        message: `"${email}" contains invalid characters or dot placement.`,
        isAlreadyMember: false
      };
    }

    const suggestedDomain = this.findMisspelledDomainSuggestion(domain);
    if (suggestedDomain) {
      const suggestedEmail = `${localPart}@${suggestedDomain}`;
      return {
        title: 'Invalid or Misspelled Email Domain',
        message: `The domain "@${domain}" appears to be misspelled. Did you mean "${suggestedEmail}"?`,
        isAlreadyMember: false,
        suggestedEmail
      };
    }

    return null;
  }

  private findMisspelledDomainSuggestion(domain: string): string | null {
    if (this.knownEmailDomains.includes(domain)) {
      return null;
    }

    const collapsed = domain.replace(/(.)\1+/g, '$1');
    for (const known of this.knownEmailDomains) {
      const knownCollapsed = known.replace(/(.)\1+/g, '$1');
      if (collapsed === knownCollapsed) {
        return known;
      }
      const dist = this.getLevenshteinDistance(domain, known);
      if (dist >= 1 && dist <= 2) {
        return known;
      }
    }

    return null;
  }

  private getLevenshteinDistance(a: string, b: string): number {
    const dp: number[][] = Array.from({ length: a.length + 1 }, () =>
      new Array(b.length + 1).fill(0)
    );
    for (let i = 0; i <= a.length; i++) dp[i][0] = i;
    for (let j = 0; j <= b.length; j++) dp[0][j] = j;

    for (let i = 1; i <= a.length; i++) {
      for (let j = 1; j <= b.length; j++) {
        const cost = a[i - 1] === b[j - 1] ? 0 : 1;
        dp[i][j] = Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost);
      }
    }
    return dp[a.length][b.length];
  }

  copyInvitationText(text: string, label: string): void {
    if (!text) return;
    navigator.clipboard.writeText(text).then(() => {
      this.messageService.add({
        severity: 'success',
        summary: 'Copied',
        detail: `${label} copied to clipboard`
      });
    });
  }

  revokeInvitation(invitation: InvitationResponse): void {
    this.invitationService.revokeInvitation(invitation.id).subscribe({
      next: () => {
        this.invitations = this.invitations.filter((i) => i.id !== invitation.id);
        if (this.lastCreatedInvitation?.id === invitation.id) {
          this.lastCreatedInvitation = null;
        }
        this.messageService.add({
          severity: 'success',
          summary: 'Invitation Revoked',
          detail: `Invitation for ${invitation.inviteeEmail} has been revoked`
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Revocation Failed',
          detail: err.error?.message || 'Failed to revoke invitation'
        });
      }
    });
  }

  backToProfile(): void {
    this.router.navigate(['/main/organization']);
  }

  onCreateAnotherOrganization(): void {
    const email =
      this.localStorage.getItem('user_email') ||
      this.currentOrganization?.address?.email ||
      '';
    if (email) {
      this.router.navigate(['/create/organization', email]);
    } else {
      this.router.navigate(['/select-organization']);
    }
  }

  onSwitchOrganization(): void {
    this.router.navigate(['/select-organization']);
  }

  private static readonly REMINDER_ALLOWED_ROLES = new Set([
    'ADMINISTRATOR',
    'CREATOR',
    'ADVISOR',
    'STANDARD',
  ]);

  private isAllowedReminderRole(rawRole?: string | null): boolean {
    const normalized = (rawRole || '').trim().toUpperCase().replace(/^ROLE_/, '');
    return OrganizationSettings.REMINDER_ALLOWED_ROLES.has(normalized);
  }

  private loadCurrentUserRoleAndReminders(organizationId: string): void {
    this.isCheckingReminderPermission = true;
    this.userService.getAuthenticatedUserDetails().subscribe({
      next: (res: Config) => {
        this.isCheckingReminderPermission = false;
        if (res.success && 'data' in res && res.data) {
          const details = res.data as PrincipalDetailsResponse;
          this.currentUserId = details.id || null;
          this.currentUserEmail = details.email || null;
          const match = details.organizationAffiliation?.organizations?.find(
            (org) => org.organizationId === organizationId
          );
          const normalized = (match?.role || '').trim().toUpperCase().replace(/^ROLE_/, '');
          this.currentUserOrgRole = normalized || null;
          const allowed = this.isAllowedReminderRole(normalized);
          this.canManageInvoiceReminders = allowed;
          this.canManageMembers = allowed;
          if (allowed) {
            this.loadOrganizationMembers();
            this.loadInvoiceReminderSettings();
            this.loadReminderCustomerContacts();
          }
        } else {
          this.canManageInvoiceReminders = false;
          this.canManageMembers = false;
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.isCheckingReminderPermission = false;
        this.canManageInvoiceReminders = false;
        this.canManageMembers = false;
        this.cdr.markForCheck();
      }
    });
  }

  loadOrganizationMembers(): void {
    if (!this.canManageMembers || !this.organizationService.getOrganizationMembers) {
      return;
    }
    this.isLoadingMembers = true;
    this.organizationService.getOrganizationMembers().subscribe({
      next: (res: Config) => {
        this.isLoadingMembers = false;
        if (res.success && 'data' in res && Array.isArray(res.data)) {
          this.organizationMembers = res.data as OrganizationMemberResponse[];
          this.memberRoleSelections = {};
          for (const member of this.organizationMembers) {
            this.memberRoleSelections[member.id] = this.normalizeMemberRole(member.role);
          }
        } else {
          this.organizationMembers = [];
          this.memberRoleSelections = {};
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoadingMembers = false;
        if (err?.status === 403) {
          this.canManageMembers = false;
        }
        this.cdr.markForCheck();
      }
    });
  }

  normalizeMemberRole(role?: string | null): string {
    const normalized = (role || '').trim().toUpperCase().replace(/^ROLE_/, '');
    if (normalized === 'CREATOR' || normalized === 'ADVISOR') return 'ADMINISTRATOR';
    if (normalized === 'INVOICE_ONLY') return 'SALES';
    if (normalized === 'READ_ONLY' || normalized === 'MEMBER' || !normalized) return 'VIEWER';
    return normalized;
  }

  getMemberDisplayName(member: OrganizationMemberResponse): string {
    if (member.fullName && member.fullName.trim()) {
      return member.fullName.trim();
    }
    if (member.status === 'PENDING') {
      return member.email || 'Pending Invitee';
    }
    if (member.email) {
      const localPart = member.email.split('@')[0];
      return localPart
        .replace(/[._-]+/g, ' ')
        .replace(/\b\w/g, (ch) => ch.toUpperCase());
    }
    return 'Organization Member';
  }

  getMemberInitials(member: OrganizationMemberResponse): string {
    const source = (member.fullName && member.fullName.trim()) || member.email || 'OM';
    const clean = source.includes('@') ? source.split('@')[0] : source;
    const parts = clean.trim().split(/[\s._-]+/).filter(Boolean);
    if (parts.length === 0) return 'OM';
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[1][0]).toUpperCase();
  }

  getMemberRoleLabel(role?: string | null, isCreator?: boolean): string {
    if (isCreator) {
      return 'Administrator (Owner)';
    }
    const normalized = this.normalizeMemberRole(role);
    const found = this.invitationRoles.find((r) => r.value === normalized);
    return found ? found.label : normalized;
  }

  isCurrentUserMember(member: OrganizationMemberResponse): boolean {
    if (member.userId && this.currentUserId && member.userId === this.currentUserId) {
      return true;
    }
    if (member.email && this.currentUserEmail) {
      return member.email.trim().toLowerCase() === this.currentUserEmail.trim().toLowerCase();
    }
    return false;
  }

  get filteredOrganizationMembers(): OrganizationMemberResponse[] {
    const q = this.memberSearch.trim().toLowerCase();
    if (!q) {
      return this.organizationMembers;
    }
    return this.organizationMembers.filter((m) => {
      const name = this.getMemberDisplayName(m).toLowerCase();
      const email = (m.email || '').toLowerCase();
      const role = this.getMemberRoleLabel(m.role, m.isCreator).toLowerCase();
      const status = (m.status || '').toLowerCase();
      return name.includes(q) || email.includes(q) || role.includes(q) || status.includes(q);
    });
  }

  onMemberRoleChange(member: OrganizationMemberResponse, nextRole: string): void {
    if (!this.canManageMembers || member.isCreator || !nextRole) {
      return;
    }
    const previousRole = this.normalizeMemberRole(member.role);
    if (nextRole === previousRole) {
      return;
    }

    this.updatingMemberRoleIds[member.id] = true;
    this.memberRoleSelections[member.id] = nextRole;

    this.organizationService.updateOrganizationMemberRole(member.id, nextRole).subscribe({
      next: (res: Config) => {
        this.updatingMemberRoleIds[member.id] = false;
        const updated = (res.success && 'data' in res && res.data)
          ? (res.data as OrganizationMemberResponse)
          : { ...member, role: nextRole };
        this.organizationMembers = this.organizationMembers.map((m) =>
          m.id === member.id ? updated : m
        );
        this.memberRoleSelections[member.id] = this.normalizeMemberRole(updated.role);
        this.messageService.add({
          severity: 'success',
          summary: 'Role Updated',
          detail: `${this.getMemberDisplayName(updated)} is now ${this.getMemberRoleLabel(updated.role, updated.isCreator)}.`,
          life: 3000
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.updatingMemberRoleIds[member.id] = false;
        this.memberRoleSelections[member.id] = previousRole;
        if (err?.status === 403) {
          this.canManageMembers = false;
        }
        this.messageService.add({
          severity: 'error',
          summary: 'Role Update Failed',
          detail: err?.error?.message || 'Could not update member role.',
          life: 4000
        });
        this.cdr.markForCheck();
      }
    });
  }

  confirmRemoveOrganizationMember(member: OrganizationMemberResponse): void {
    if (!this.canManageMembers || member.isCreator) {
      return;
    }
    this.memberToRemove = member;
    this.showRemoveMemberDrawer = true;
    this.cdr.markForCheck();
  }

  closeRemoveMemberDrawer(): void {
    if (this.isRemovingSelectedMember) {
      return;
    }
    this.showRemoveMemberDrawer = false;
    this.memberToRemove = null;
    this.cdr.markForCheck();
  }

  executeRemoveOrganizationMember(): void {
    if (!this.memberToRemove || this.isRemovingSelectedMember) {
      return;
    }
    this.removeOrganizationMember(this.memberToRemove);
  }

  private removeOrganizationMember(member: OrganizationMemberResponse): void {
    this.removingMemberIds[member.id] = true;
    this.isRemovingSelectedMember = true;
    const displayName = this.getMemberDisplayName(member);

    this.organizationService.removeOrganizationMember(member.id).subscribe({
      next: () => {
        this.removingMemberIds[member.id] = false;
        this.isRemovingSelectedMember = false;
        this.showRemoveMemberDrawer = false;
        this.memberToRemove = null;
        this.organizationMembers = this.organizationMembers.filter((m) => m.id !== member.id);
        delete this.memberRoleSelections[member.id];
        if (member.status === 'PENDING') {
          this.loadInvitations();
        }
        this.messageService.add({
          severity: 'success',
          summary: 'Member Removed',
          detail: `${displayName} has been removed from the organization.`,
          life: 3000
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.removingMemberIds[member.id] = false;
        this.isRemovingSelectedMember = false;
        if (err?.status === 403) {
          this.canManageMembers = false;
        }
        this.messageService.add({
          severity: 'error',
          summary: 'Removal Failed',
          detail: err?.error?.message || 'Could not remove organization member.',
          life: 4000
        });
        this.cdr.markForCheck();
      }
    });
  }

  loadInvoiceReminderSettings(): void {
    if (!this.canManageInvoiceReminders) {
      return;
    }
    this.isLoadingInvoiceReminders = true;
    this.invoiceReminderService.getSettings().subscribe({
      next: (res: Config) => {
        this.isLoadingInvoiceReminders = false;
        if (res.success && 'data' in res && res.data) {
          const settings = res.data as InvoiceReminderSettingsResponse;
          this.invoiceRemindersEnabled = !!settings.enabled;
          this.invoiceReminderDaysBefore = settings.daysBeforeDue ?? 3;
          this.originalInvoiceRemindersEnabled = this.invoiceRemindersEnabled;
          this.originalInvoiceReminderDaysBefore = this.invoiceReminderDaysBefore;
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoadingInvoiceReminders = false;
        if (err?.status === 403) {
          this.canManageInvoiceReminders = false;
        }
        this.cdr.markForCheck();
      }
    });
  }

  loadReminderCustomerContacts(): void {
    if (!this.canManageInvoiceReminders) {
      return;
    }
    this.isLoadingReminderContacts = true;
    this.invoiceReminderService.getCustomerContacts().subscribe({
      next: (res: Config) => {
        this.isLoadingReminderContacts = false;
        if (res.success && 'data' in res && Array.isArray(res.data)) {
          this.reminderCustomerContacts = res.data as InvoiceReminderContactResponse[];
        } else {
          this.reminderCustomerContacts = [];
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoadingReminderContacts = false;
        this.reminderCustomerContacts = [];
        if (err?.status === 403) {
          this.canManageInvoiceReminders = false;
        }
        this.cdr.markForCheck();
      }
    });
  }

  hasInvoiceReminderSettingsChanged(): boolean {
    return (
      this.invoiceRemindersEnabled !== this.originalInvoiceRemindersEnabled ||
      Number(this.invoiceReminderDaysBefore) !== Number(this.originalInvoiceReminderDaysBefore)
    );
  }

  onInvoiceRemindersToggleClick(event?: Event): void {
    event?.preventDefault();
    event?.stopPropagation();

    if (!this.canManageInvoiceReminders || this.isSavingInvoiceReminders) {
      return;
    }

    if (this.invoiceRemindersEnabled) {
      this.confirmDisableInvoiceReminders(false);
    } else {
      this.invoiceRemindersEnabled = true;
      this.cdr.markForCheck();
      this.saveInvoiceReminderSettings();
    }
  }

  confirmDisableInvoiceReminders(checked: boolean): void {
    if (!this.canManageInvoiceReminders || this.isSavingInvoiceReminders) {
      this.invoiceRemindersEnabled = this.originalInvoiceRemindersEnabled;
      this.cdr.markForCheck();
      return;
    }

    if (checked) {
      this.invoiceRemindersEnabled = true;
      this.cdr.markForCheck();
      return;
    }

    // Keep state firmly enabled while the confirmation dialog is open
    this.invoiceRemindersEnabled = true;
    this.cdr.markForCheck();

    const days = Number(this.invoiceReminderDaysBefore ?? 3);
    const scheduleLabel =
      days === 0
        ? 'on the invoice due date'
        : `${days} ${days === 1 ? 'day' : 'days'} before the invoice due date`;

    const data: DialogData = {
      subtitle: 'Automated Billing Reminders',
      title: 'Turn Off Invoice Reminders?',
      messages: [
        'Turning off invoice reminders will <strong>stop all automated due-date reminder emails and Merra in-app notifications</strong> for your organization\'s outstanding customer invoices.',
        'Customers with unpaid authorised or submitted invoices will no longer be reminded automatically before their due date unless you follow up manually.'
      ],
      highlights: [
        `Your configured reminder schedule (${scheduleLabel}) and individual customer contact exclusions will remain saved.`,
        'You can re-enable automated invoice reminders at any time from Organization Settings.'
      ],
      footnote: this.originalInvoiceRemindersEnabled
        ? 'Proceeding will immediately turn off automated invoice reminders for your organization.'
        : 'Click "Save Reminder Settings" whenever you want to update your organization\'s reminder preferences.',
      icon: 'warning',
      isHtml: true,
      confirmLabel: 'Turn Off Reminders',
      cancelLabel: 'Keep Enabled',
      confirmColor: 'warn'
    };

    const ref = this.dialogService.open(Dialog, {
      data,
      header: 'Turn Off Invoice Reminders?',
      width: '480px',
      modal: true,
      dismissableMask: true
    });

    ref?.onClose.subscribe((confirmed: boolean) => {
      if (confirmed === true && this.canManageInvoiceReminders) {
        this.invoiceRemindersEnabled = false;
        this.cdr.markForCheck();
        if (this.originalInvoiceRemindersEnabled) {
          this.saveInvoiceReminderSettings();
        }
      } else {
        this.invoiceRemindersEnabled = true;
        this.cdr.markForCheck();
      }
    });
  }

  saveInvoiceReminderSettings(): void {
    if (!this.canManageInvoiceReminders) {
      this.messageService.add({
        severity: 'error',
        summary: 'Access Denied',
        detail: 'Only organization Administrators and Standard members can modify invoice reminder settings.',
      });
      return;
    }
    const days = Math.max(0, Math.min(365, Number(this.invoiceReminderDaysBefore ?? 3)));
    this.invoiceReminderDaysBefore = days;
    this.isSavingInvoiceReminders = true;
    this.invoiceReminderService
      .updateSettings({
        enabled: this.invoiceRemindersEnabled,
        daysBeforeDue: days,
      })
      .subscribe({
        next: (res: Config) => {
          this.isSavingInvoiceReminders = false;
          if (res.success && 'data' in res && res.data) {
            const updated = res.data as InvoiceReminderSettingsResponse;
            this.invoiceRemindersEnabled = !!updated.enabled;
            this.invoiceReminderDaysBefore = updated.daysBeforeDue;
            this.originalInvoiceRemindersEnabled = this.invoiceRemindersEnabled;
            this.originalInvoiceReminderDaysBefore = this.invoiceReminderDaysBefore;
            this.messageService.add({
              severity: 'success',
              summary: 'Invoice Reminders Updated',
              detail: updated.enabled
                ? `Customer reminders enabled (${updated.daysBeforeDue} day(s) before due date).`
                : 'Customer invoice reminders have been turned off.',
            });
          }
          this.cdr.markForCheck();
        },
        error: (err) => {
          this.isSavingInvoiceReminders = false;
          this.invoiceRemindersEnabled = this.originalInvoiceRemindersEnabled;
          if (err?.status === 403) {
            this.canManageInvoiceReminders = false;
          }
          this.messageService.add({
            severity: 'error',
            summary: 'Update Failed',
            detail: err?.error?.message || 'Could not update invoice reminder settings.',
          });
          this.cdr.markForCheck();
        }
      });
  }

  toggleCustomerReminderExclusion(contact: InvoiceReminderContactResponse, excluded: boolean): void {
    if (!this.canManageInvoiceReminders) {
      contact.excludeFromInvoiceReminders = !excluded;
      this.cdr.markForCheck();
      return;
    }
    this.togglingContactIds[contact.contactId] = true;
    this.invoiceReminderService.setContactExclusion(contact.contactId, excluded).subscribe({
      next: (res: Config) => {
        this.togglingContactIds[contact.contactId] = false;
        if (res.success && 'data' in res && res.data) {
          const updated = res.data as InvoiceReminderContactResponse;
          this.reminderCustomerContacts = this.reminderCustomerContacts.map((c) =>
            c.contactId === updated.contactId ? updated : c
          );
          this.messageService.add({
            severity: 'success',
            summary: excluded ? 'Customer Excluded' : 'Customer Included',
            detail: excluded
              ? `${contact.name} will no longer receive automated invoice reminders.`
              : `${contact.name} will receive automated invoice reminders.`,
          });
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.togglingContactIds[contact.contactId] = false;
        contact.excludeFromInvoiceReminders = !excluded;
        this.messageService.add({
          severity: 'error',
          summary: 'Update Failed',
          detail: err?.error?.message || 'Failed to update contact reminder preference.',
        });
        this.cdr.markForCheck();
      }
    });
  }

  get filteredReminderContacts(): InvoiceReminderContactResponse[] {
    const q = this.reminderContactSearch.trim().toLowerCase();
    if (!q) {
      return this.reminderCustomerContacts;
    }
    return this.reminderCustomerContacts.filter(
      (c) =>
        c.name.toLowerCase().includes(q) ||
        (c.emailAddress && c.emailAddress.toLowerCase().includes(q)) ||
        (c.accountNumber && c.accountNumber.toLowerCase().includes(q))
    );
  }

  get excludedReminderCount(): number {
    return this.reminderCustomerContacts.filter((c) => c.excludeFromInvoiceReminders).length;
  }
}
