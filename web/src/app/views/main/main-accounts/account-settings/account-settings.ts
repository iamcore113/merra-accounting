import { Component, OnInit, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterModule } from '@angular/router';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { TagModule } from 'primeng/tag';
import { IconFieldModule } from 'primeng/iconfield';
import { InputIconModule } from 'primeng/inputicon';
import { TooltipModule } from 'primeng/tooltip';
import { SkeletonModule } from 'primeng/skeleton';
import { MessageService } from 'primeng/api';
import { AccountService } from '../../../../shared/services/account-service';
import { AccountItem } from '../../../../shared/models/accounts';

@Component({
  selector: 'app-account-settings',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    TableModule,
    ButtonModule,
    InputTextModule,
    TagModule,
    IconFieldModule,
    InputIconModule,
    TooltipModule,
    SkeletonModule,
  ],
  templateUrl: './account-settings.html',
  styleUrl: './account-settings.scss',
})
export class AccountSettings implements OnInit {
  private readonly accountService = inject(AccountService);
  private readonly messageService = inject(MessageService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);

  archivedAccounts: AccountItem[] = [];
  isLoading = true;
  searchQuery = '';
  restoringAccountIds = new Set<string>();

  // Pagination state
  pageSize = 10;
  first = 0;
  readonly rowsPerPageOptions = [10, 25, 50];

  readonly skeletonRows: AccountItem[] = Array.from({ length: 4 }, (_, i) => ({
    organizationID: '',
    accountID: `skeleton-${i}`,
    code: '',
    accountName: '',
    accountType: '',
    category: 'ASSET',
    entryType: 'DEBIT',
    status: 'ARCHIVED',
    description: '',
    taxType: 'NONE',
  }));

  ngOnInit(): void {
    this.loadArchivedAccounts();
  }

  backToAccounts(): void {
    this.router.navigate(['/main/accounts']);
  }

  loadArchivedAccounts(): void {
    this.isLoading = true;
    this.accountService.getAllAccounts().subscribe({
      next: (res) => {
        this.isLoading = false;
        if (res.success && Array.isArray(res.data)) {
          this.archivedAccounts = res.data
            .filter((acc) => (acc.status || 'ACTIVE').toUpperCase() === 'ARCHIVED')
            .map((acc) => {
              const cat = acc.category || this.inferCategory(acc.code, acc.accountType);
              const entry = acc.entryType || (cat === 'ASSET' || cat === 'EXPENSE' ? 'DEBIT' : 'CREDIT');
              return {
                ...acc,
                category: cat,
                entryType: entry,
                status: 'ARCHIVED',
                taxType: acc.taxType || 'NONE',
              };
            });
        } else {
          this.archivedAccounts = [];
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoading = false;
        console.error('Failed to load archived accounts:', err);
        this.archivedAccounts = [];
        this.cdr.markForCheck();
      },
    });
  }

  private inferCategory(code: string, accountType?: string): string {
    const t = (accountType || '').toUpperCase();
    if (t.includes('ASSET') || t.includes('INVENTORY')) return 'ASSET';
    if (t.includes('LIABILITY')) return 'LIABILITY';
    if (t.includes('EQUITY')) return 'EQUITY';
    if (t.includes('REVENUE') || t.includes('INCOME')) return 'REVENUE';
    if (t.includes('EXPENSE') || t.includes('COST')) return 'EXPENSE';

    const c = (code || '').trim();
    if (c.startsWith('1')) return 'ASSET';
    if (c.startsWith('2')) return 'LIABILITY';
    if (c.startsWith('3')) return 'EQUITY';
    if (c.startsWith('4')) return 'REVENUE';
    return 'EXPENSE';
  }

  get filteredArchivedAccounts(): AccountItem[] {
    const q = this.searchQuery.trim().toLowerCase();
    if (!q) return this.archivedAccounts;

    return this.archivedAccounts.filter(
      (acc) =>
        acc.code.toLowerCase().includes(q) ||
        acc.accountName.toLowerCase().includes(q) ||
        (acc.accountType || '').toLowerCase().includes(q) ||
        (acc.category || '').toLowerCase().includes(q) ||
        (acc.description || '').toLowerCase().includes(q)
    );
  }

  get tableData(): AccountItem[] {
    return this.isLoading ? this.skeletonRows : this.filteredArchivedAccounts;
  }

  onSearchChange(): void {
    this.first = 0;
  }

  onPageChange(event: { first: number; rows: number }): void {
    this.first = event.first;
    this.pageSize = event.rows;
  }

  isRestoring(accountId: string): boolean {
    return this.restoringAccountIds.has(accountId);
  }

  restoreAccount(account: AccountItem): void {
    if (this.restoringAccountIds.has(account.accountID)) return;

    this.restoringAccountIds.add(account.accountID);
    this.accountService.updateAccountStatus(account.accountID, 'ACTIVE').subscribe({
      next: (res) => {
        this.restoringAccountIds.delete(account.accountID);
        if (res.success) {
          this.archivedAccounts = this.archivedAccounts.filter(
            (a) => a.accountID !== account.accountID
          );
          if (this.first >= this.filteredArchivedAccounts.length && this.first > 0) {
            this.first = Math.max(0, this.first - this.pageSize);
          }
          this.messageService.add({
            severity: 'success',
            summary: 'Account Restored',
            detail: `${account.code} — ${account.accountName} is now active.`,
            life: 3000,
          });
          this.cdr.markForCheck();
        }
      },
      error: (err) => {
        this.restoringAccountIds.delete(account.accountID);
        const msg = err.error?.message || err.message || 'Failed to restore account.';
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: msg,
          life: 4000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  getCategorySeverity(category?: string): 'info' | 'warn' | 'secondary' | 'success' | 'danger' | 'contrast' {
    switch (category?.toUpperCase()) {
      case 'ASSET':
        return 'info';
      case 'LIABILITY':
        return 'warn';
      case 'EQUITY':
        return 'secondary';
      case 'REVENUE':
        return 'success';
      case 'EXPENSE':
        return 'danger';
      default:
        return 'secondary';
    }
  }
}
