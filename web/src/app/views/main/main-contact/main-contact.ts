import { Component, OnInit, OnDestroy, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterModule } from '@angular/router';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { CheckboxModule } from 'primeng/checkbox';
import { FormsModule } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { SplitButtonModule } from 'primeng/splitbutton';
import { MenuItem } from 'primeng/api';
import { InputTextModule } from 'primeng/inputtext';
import { IconFieldModule } from 'primeng/iconfield';
import { InputIconModule } from 'primeng/inputicon';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { TooltipModule } from 'primeng/tooltip';
import { DrawerModule } from 'primeng/drawer';
import { Subject, Subscription, debounceTime, distinctUntilChanged } from 'rxjs';
import { ContactService } from '../../../shared/services/contact-service';
import { ContactsByOrganizationResponse } from '../../../shared/models/contacts';
import { PaymentTerms } from '../../../shared/models/organization';
import { formatPaymentTermSummary, isTermConfigured } from '../../../shared/utils/payment-terms.util';
import { NewContact } from './new-contact/new-contact';

export interface ContactTableRow {
  id: string;
  accountNumber: string;
  name: string;
  emailAddress: string;
  isSupplier: boolean;
  isCustomer: boolean;
  status: string;
  isTenant?: boolean;
  counterPartyId?: string | null;
  counterpartyKey?: string | null;
  paymentTerms?: PaymentTerms | null;
  paymentTermsLabel: string;
  hasCustomPaymentTerms: boolean;
}

@Component({
  selector: 'app-main-contact',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    TableModule,
    CheckboxModule,
    FormsModule,
    ButtonModule,
    SplitButtonModule,
    InputTextModule,
    IconFieldModule,
    InputIconModule,
    TagModule,
    SkeletonModule,
    TooltipModule,
    DrawerModule,
    NewContact,
  ],
  templateUrl: './main-contact.html',
  styleUrl: './main-contact.scss',
})
export class MainContact implements OnInit, OnDestroy {
  private readonly contactService = inject(ContactService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);

  readonly newContactMenuItems: MenuItem[] = [
    {
      label: 'Create Contact',
      icon: 'pi pi-user-plus',
      command: () => this.goToNewContact(),
    },
    {
      label: 'Import',
      icon: 'pi pi-upload',
      command: () => this.goToImportContacts(),
    },
  ];

  searchQuery = '';
  selectedContacts: ContactTableRow[] = [];
  contacts: ContactTableRow[] = [];
  isLoading = true;
  showNewContactDrawer = false;

  // Pagination state (0-indexed page for Spring Boot PageRequest)
  currentPage = 0;
  pageSize = 10;
  first = 0;
  totalRecords = 0;
  readonly rowsPerPageOptions = [10, 25, 50];

  private readonly searchSubject = new Subject<string>();
  private searchSub?: Subscription;
  private hasLoadedOnce = false;

  readonly skeletonRows: ContactTableRow[] = Array.from({ length: 5 }, (_, i) => ({
    id: `skeleton-${i}`,
    accountNumber: '',
    name: '',
    emailAddress: '',
    isSupplier: false,
    isCustomer: false,
    status: '',
    isTenant: false,
    paymentTerms: null,
    paymentTermsLabel: '',
    hasCustomPaymentTerms: false,
  }));

  ngOnInit(): void {
    this.searchSub = this.searchSubject
      .pipe(debounceTime(300), distinctUntilChanged())
      .subscribe((term) => {
        this.currentPage = 0;
        this.first = 0;
        this.loadContacts(0, this.pageSize, term);
      });

    this.loadContacts(0, this.pageSize, this.searchQuery);
  }

  ngOnDestroy(): void {
    this.searchSub?.unsubscribe();
  }

  onSearchChange(value: string): void {
    this.searchQuery = value;
    this.searchSubject.next(value.trim());
  }

  onLazyLoad(event: TableLazyLoadEvent): void {
    const nextRows = event.rows ?? this.pageSize;
    const nextFirst = event.first ?? 0;
    const nextPage = Math.floor(nextFirst / nextRows);

    // Avoid duplicate fetch triggered by PrimeNG initial lazy load on mount
    if (!this.hasLoadedOnce) {
      this.hasLoadedOnce = true;
      return;
    }

    this.first = nextFirst;
    this.pageSize = nextRows;
    this.currentPage = nextPage;
    this.loadContacts(nextPage, nextRows, this.searchQuery.trim());
  }

  loadContacts(page = this.currentPage, size = this.pageSize, search = this.searchQuery.trim()): void {
    this.isLoading = true;
    this.contactService.getContactsPaged(page, size, search).subscribe({
      next: (res) => {
        this.isLoading = false;
        this.hasLoadedOnce = true;
        if (res.success && res.data) {
          this.contacts = (res.data.items as ContactsByOrganizationResponse[]).map((c) => ({
            id: c.contactId,
            accountNumber: c.accountNumber || '',
            name: c.contactName,
            emailAddress: c.emailAddress || '',
            isSupplier: !!c.isSupplier,
            isCustomer: !!c.isCustomer,
            status: c.status || 'ACTIVE',
            isTenant: !!c.isTenant,
            counterPartyId: c.counterPartyId || null,
            counterpartyKey: c.counterpartyKey || null,
            paymentTerms: c.paymentTerms || null,
            paymentTermsLabel: this.buildPaymentTermsLabel(c.paymentTerms),
            hasCustomPaymentTerms:
              isTermConfigured(c.paymentTerms?.sales) || isTermConfigured(c.paymentTerms?.bills),
          }));
          this.totalRecords = res.data.totalElements ?? 0;
          this.currentPage = res.data.page ?? page;
          this.pageSize = res.data.size ?? size;
          this.first = this.currentPage * this.pageSize;
        } else {
          this.contacts = [];
          this.totalRecords = 0;
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoading = false;
        this.hasLoadedOnce = true;
        this.contacts = [];
        this.totalRecords = 0;
        console.error('Failed to load contacts:', err.error?.message || err.message || err);
        this.cdr.markForCheck();
      },
    });
  }

  get tableData(): ContactTableRow[] {
    return this.isLoading ? this.skeletonRows : this.contacts;
  }

  goToNewContact(): void {
    this.showNewContactDrawer = true;
  }

  closeNewContactDrawer(): void {
    this.showNewContactDrawer = false;
  }

  onContactCreated(): void {
    this.showNewContactDrawer = false;
    this.loadContacts(this.currentPage, this.pageSize, this.searchQuery.trim());
  }

  goToImportContacts(): void {
    this.router.navigate(['/main/contacts/import']);
  }

  private buildPaymentTermsLabel(terms?: PaymentTerms | null): string {
    const parts: string[] = [];
    if (isTermConfigured(terms?.sales)) {
      parts.push(`Sales: ${formatPaymentTermSummary(terms?.sales, 'sales')}`);
    }
    if (isTermConfigured(terms?.bills)) {
      parts.push(`Bills: ${formatPaymentTermSummary(terms?.bills, 'bills')}`);
    }
    return parts.length > 0 ? parts.join(' • ') : 'Org default';
  }

  getStatusSeverity(status: string): 'secondary' | 'info' | 'success' | 'warn' | 'danger' | 'contrast' {
    switch (status?.toUpperCase()) {
      case 'ACTIVE':
        return 'success';
      case 'ARCHIVED':
        return 'secondary';
      case 'GDPRREQUEST':
        return 'warn';
      default:
        return 'info';
    }
  }
}
