import { Component, Input, OnInit, OnChanges, OnDestroy, SimpleChanges, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule, Location } from '@angular/common';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { TooltipModule } from 'primeng/tooltip';
import { TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { InvoiceService } from '../../../../shared/services/invoice-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { InvoiceDetailResponse, InvoiceLogoMode } from '../../../../shared/models/invoice';

export interface InvoicePreviewLineItem {
  item?: string;
  description?: string;
  account?: string;
  quantity: number;
  price: number;
  discount?: number;
  taxRate?: number;
  amount: number;
}

export interface InvoicePreviewData {
  id?: string;
  invoiceNumber: string;
  organizationName: string;
  organizationLegalName?: string;
  organizationEmail?: string;
  organizationPhone?: string;
  organizationWebsite?: string;
  organizationAddress?: string;
  organizationTaxNumber?: string;
  type: string; // 'CUSTOMER_INVOICE' | 'SUPPLIER_INVOICE'
  typeName?: string;
  contactName: string;
  contactFirstName?: string;
  contactLastName?: string;
  contactEmail?: string;
  contactPhone?: string;
  contactAddress?: string;
  contactAccountNumber?: string;
  contactTypeInitials?: string;
  date: string | Date;
  dueDate: string | Date;
  lineAmountTypes?: 'EXCLUSIVE' | 'INCLUSIVE' | 'NO_TAX';
  status: string; // 'DRAFT' | 'APPROVED' | 'PAID' | 'SUBMITTED' | 'AUTHORISED'
  reference?: string;
  currencySymbol?: string;
  lineItems: InvoicePreviewLineItem[];
  subTotal: number;
  totalDiscount?: number;
  totalTax: number;
  grandTotal: number;
  notes?: string;
  logoMode?: InvoiceLogoMode;
  customLogo?: string | null;
  organizationLogoUrl?: string | null;
  bankDetails?: {
    bankName: string;
    accountName: string;
    accountNumber: string;
    routingNumber?: string;
    swiftBic?: string;
  };
}

export function mapInvoiceDetailToPreviewData(d: InvoiceDetailResponse): InvoicePreviewData {
  return {
    id: d.id,
    invoiceNumber: d.invoiceNumber,
    organizationName: d.organizationName || 'Current Organization',
    organizationLegalName: d.organizationLegalName,
    organizationEmail: d.organizationEmail,
    organizationPhone: d.organizationPhone,
    organizationWebsite: d.organizationWebsite,
    organizationAddress: d.organizationAddress,
    organizationTaxNumber: d.organizationTaxNumber,
    type: d.type === 'CUSTOMER' ? 'CUSTOMER_INVOICE' : 'SUPPLIER_INVOICE',
    typeName: d.typeName,
    contactName: d.contactName,
    contactFirstName: d.contactFirstName,
    contactLastName: d.contactLastName,
    contactEmail: d.contactEmail,
    contactPhone: d.contactPhone,
    contactAddress: d.contactAddress,
    contactAccountNumber: d.contactAccountNumber,
    contactTypeInitials: d.contactTypeInitials,
    date: d.date,
    dueDate: d.dueDate,
    lineAmountTypes: (d.lineAmountTypes as any) || 'EXCLUSIVE',
    status: d.status,
    reference: d.reference,
    currencySymbol: '$',
    lineItems: (d.lineItems || []).map((li: any) => ({
      item: li.itemName || li.itemCode || li.description,
      description: li.description,
      account: li.accountCode,
      quantity: li.quantity,
      price: li.unitAmount,
      discount: li.discountRate || 0,
      taxRate: 15,
      amount: li.total || li.lineAmount
    })),
    subTotal: d.subTotal || 0,
    totalTax: Number(d.totalTax) || 0,
    grandTotal: Number(d.grandTotal) || 0,
    notes: d.note?.trim() || 'Payment is due within agreed terms. Please quote invoice number upon remittance.',
    logoMode: d.logoMode || 'MERRA',
    customLogo: d.customLogo || null
  };
}

@Component({
  selector: 'app-invoice-preview',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    ButtonModule,
    TagModule,
    TooltipModule,
    TableModule,
    SkeletonModule
  ],
  templateUrl: './invoice-preview.html',
  styleUrl: './invoice-preview.scss',
})
export class InvoicePreview implements OnInit, OnChanges, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly invoiceService = inject(InvoiceService);
  private readonly organizationService = inject(OrganizationService);
  private readonly cdr = inject(ChangeDetectorRef);

  @Input() invoice?: InvoicePreviewData;
  @Input() isModal = false;
  @Input() isLoading = false;

  private fetchedOrgLogoUrl: string | null = null;
  private hasAttemptedOrgLogoFetch = false;
  readonly skeletonRows = [1, 2, 3];

  readonly defaultSampleInvoice: InvoicePreviewData = {
    id: 'inv-preview-default',
    invoiceNumber: 'INV-2026-0001',
    organizationName: 'Oscorp Industries',
    organizationEmail: 'billing@oscorp.com',
    organizationPhone: '+1 (555) 019-2834',
    organizationAddress: '100 Innovation Way, Suite 400, New York, NY 10001',
    organizationTaxNumber: 'US-94829103',
    type: 'CUSTOMER_INVOICE',
    typeName: 'Customer Invoice (Sales)',
    contactName: 'Acme Corporation',
    contactEmail: 'accounts@acmecorp.com',
    contactPhone: '+1 (555) 349-8821',
    contactAddress: '742 Evergreen Terrace, Springfield, OR 97477',
    contactAccountNumber: 'CUST-1001',
    contactTypeInitials: 'CT',
    date: new Date('2026-10-15'),
    dueDate: new Date('2026-11-15'),
    lineAmountTypes: 'EXCLUSIVE',
    status: 'AUTHORISED',
    reference: 'PO-88492',
    currencySymbol: '$',
    lineItems: [
      {
        item: 'Web Development',
        description: 'Frontend architectural setup, navigation, and reactive invoice forms',
        account: 'Sales (200)',
        quantity: 40,
        price: 120.0,
        discount: 5,
        taxRate: 15,
        amount: 4560.0
      },
      {
        item: 'Consulting',
        description: 'Database schema optimization and multi-tenant unique constraint audit',
        account: 'Sales (200)',
        quantity: 10,
        price: 150.0,
        discount: 0,
        taxRate: 15,
        amount: 1500.0
      },
      {
        item: 'Cloud Infrastructure',
        description: 'PostgreSQL instance migration and secure containerized environment provisioning',
        account: 'Office Expenses (420)',
        quantity: 1,
        price: 350.0,
        discount: 0,
        taxRate: 15,
        amount: 350.0
      }
    ],
    subTotal: 6410.0,
    totalDiscount: 240.0,
    totalTax: 961.5,
    grandTotal: 7371.5,
    notes: 'Payment is due within 30 days of invoice date. Please reference the invoice number when making electronic transfer.',
    bankDetails: {
      bankName: 'Silicon Valley Commercial Bank',
      accountName: 'Oscorp Industries Global LLC',
      accountNumber: '4829-1029-4481',
      routingNumber: '021000021',
      swiftBic: 'SVCBUS33'
    }
  };

  ngOnInit(): void {
    if (this.invoice || this.isModal) {
      this.ensureOrganizationLogoLoaded();
      return;
    }

    // Check if invoice data was passed through router state
    const navState = history.state?.invoiceData as InvoicePreviewData | undefined;
    if (navState) {
      this.invoice = navState;
      this.ensureOrganizationLogoLoaded();
      return;
    }

    // Check route parameter :id
    const invoiceId = this.route.snapshot.paramMap.get('id');
    if (invoiceId) {
      this.isLoading = true;
      this.invoiceService.getInvoiceById(invoiceId).subscribe({
        next: (res) => {
          this.isLoading = false;
          if (res.success && res.data) {
            this.invoice = mapInvoiceDetailToPreviewData(res.data);
          } else {
            this.invoice = this.findFallbackInvoiceById(invoiceId);
          }
          this.ensureOrganizationLogoLoaded();
          this.cdr.markForCheck();
        },
        error: () => {
          this.isLoading = false;
          this.invoice = this.findFallbackInvoiceById(invoiceId);
          this.cdr.markForCheck();
        }
      });
      return;
    }

    // Fallback to rich default invoice
    this.invoice = { ...this.defaultSampleInvoice };
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['invoice']) {
      this.ensureOrganizationLogoLoaded();
    }
  }

  ngOnDestroy(): void {
    if (this.fetchedOrgLogoUrl) {
      URL.revokeObjectURL(this.fetchedOrgLogoUrl);
      this.fetchedOrgLogoUrl = null;
    }
  }

  private ensureOrganizationLogoLoaded(): void {
    if (
      this.invoice?.logoMode === 'ORGANIZATION' &&
      !this.invoice.organizationLogoUrl &&
      !this.fetchedOrgLogoUrl &&
      !this.hasAttemptedOrgLogoFetch
    ) {
      this.hasAttemptedOrgLogoFetch = true;
      this.organizationService.getProfileImage().subscribe({
        next: (blob) => {
          if (blob && blob.size > 0) {
            this.fetchedOrgLogoUrl = URL.createObjectURL(blob);
            this.cdr.markForCheck();
          }
        },
        error: () => {
          // 404 means organization has no profile image
        },
      });
    }
  }

  get resolvedLogoUrl(): string | null {
    const mode = this.invoice?.logoMode || 'MERRA';
    switch (mode) {
      case 'NONE':
        return null;
      case 'CUSTOM':
        return this.invoice?.customLogo || null;
      case 'ORGANIZATION':
        return this.invoice?.organizationLogoUrl || this.fetchedOrgLogoUrl || null;
      case 'MERRA':
      default:
        return 'merra-logo.svg';
    }
  }

  get isCustomOrOrgLogo(): boolean {
    const mode = this.invoice?.logoMode || 'MERRA';
    return mode === 'ORGANIZATION' || mode === 'CUSTOM';
  }

  private findFallbackInvoiceById(id: string): InvoicePreviewData {
    return {
      ...this.defaultSampleInvoice,
      id,
      invoiceNumber: id.toUpperCase().startsWith('INV-') ? id : `INV-${id}`
    };
  }

  getStatusSeverity(status?: string): 'success' | 'info' | 'warn' | 'danger' | 'secondary' {
    switch (status?.toUpperCase()) {
      case 'PAID':
        return 'success';
      case 'APPROVED':
      case 'AUTHORISED':
        return 'info';
      case 'SUBMITTED':
        return 'warn';
      case 'VOIDED':
        return 'danger';
      case 'DRAFT':
      default:
        return 'secondary';
    }
  }

  printInvoice(): void {
    window.print();
  }

  downloadPdf(): void {
    window.print();
  }

  goBack(): void {
    if (window.history.length > 1) {
      this.location.back();
    } else {
      this.router.navigate(['/main/invoice']);
    }
  }

  editInvoice(): void {
    if (this.invoice?.id) {
      this.router.navigate(['/main/invoice', this.invoice.id]);
    } else {
      this.router.navigate(['/main/invoice/new'], {
        state: { editInvoiceData: this.invoice }
      });
    }
  }

  formatDate(val: string | Date | undefined): string {
    if (!val) return '—';
    const d = new Date(val);
    if (isNaN(d.getTime())) return String(val);
    return d.toLocaleDateString('en-US', {
      year: 'numeric',
      month: 'short',
      day: 'numeric'
    });
  }

  get showOrganizationLegalName(): boolean {
    const display = (this.invoice?.organizationName || '').trim().toLowerCase();
    const legal = (this.invoice?.organizationLegalName || '').trim().toLowerCase();
    return Boolean(legal && display && legal !== display);
  }

  get contactFullName(): string | null {
    const parts = [this.invoice?.contactFirstName, this.invoice?.contactLastName]
      .map((p) => (p || '').trim())
      .filter(Boolean);
    return parts.length > 0 ? parts.join(' ') : null;
  }
}

