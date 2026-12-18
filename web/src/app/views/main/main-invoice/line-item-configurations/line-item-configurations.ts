import { Component, OnInit, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { FormBuilder, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { TextareaModule } from 'primeng/textarea';
import { SelectModule } from 'primeng/select';
import { DialogModule } from 'primeng/dialog';
import { IconFieldModule } from 'primeng/iconfield';
import { InputIconModule } from 'primeng/inputicon';
import { TooltipModule } from 'primeng/tooltip';
import { SkeletonModule } from 'primeng/skeleton';
import { MessageService } from 'primeng/api';

import { LineItemService } from '../../../../shared/services/line-item-service';
import { AccountService } from '../../../../shared/services/account-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { UserService } from '../../../../shared/services/user-service';
import { CatalogLineItem, CatalogLineItemRequest } from '../../../../shared/models/line-item';
import { CurrentOrganizationResponse, PrincipalDetailsResponse } from '../../../../shared/models/organization';

export interface AccountSelectOption {
  code: string;
  name: string;
  label: string;
}

@Component({
  selector: 'app-line-item-configurations',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    FormsModule,
    ReactiveFormsModule,
    TableModule,
    ButtonModule,
    InputTextModule,
    TextareaModule,
    SelectModule,
    DialogModule,
    IconFieldModule,
    InputIconModule,
    TooltipModule,
    SkeletonModule,
  ],
  templateUrl: './line-item-configurations.html',
  styleUrl: './line-item-configurations.scss',
})
export class LineItemConfigurations implements OnInit {
  private readonly lineItemService = inject(LineItemService);
  private readonly accountService = inject(AccountService);
  private readonly organizationService = inject(OrganizationService);
  private readonly userService = inject(UserService);
  private readonly messageService = inject(MessageService);
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);

  private static readonly MANAGE_ALLOWED_ROLES = new Set([
    'ADMINISTRATOR',
    'CREATOR',
    'ADVISOR',
    'STANDARD',
  ]);

  lineItems: CatalogLineItem[] = [];
  searchQuery = '';
  isLoading = true;
  isCheckingPermission = true;
  canManageLineItems = false;
  currentUserRole: string | null = null;

  accountOptions: AccountSelectOption[] = [
    { code: '400', name: 'Sales Revenue', label: 'Sales Revenue (400)' },
    { code: '410', name: 'Service Income', label: 'Service Income (410)' },
    { code: '500', name: 'Office Expenses', label: 'Office Expenses (500)' },
    { code: '510', name: 'Marketing & Advertising', label: 'Marketing & Advertising (510)' },
    { code: '530', name: 'Cost of Goods Sold', label: 'Cost of Goods Sold (530)' },
  ];

  // Create / Edit dialog state
  showFormDialog = false;
  editingItem: CatalogLineItem | null = null;
  lineItemForm!: FormGroup;
  isSaving = false;

  // Delete dialog state
  showDeleteDialog = false;
  itemToDelete: CatalogLineItem | null = null;
  isDeleting = false;

  readonly skeletonRows: CatalogLineItem[] = Array.from({ length: 4 }, (_, i) => ({
    id: `skeleton-${i}`,
    name: '',
    description: '',
    quantity: 1,
    unitAmount: 0,
    accountCode: '',
  }));

  ngOnInit(): void {
    this.initForm();
    this.resolvePermissions();
    this.loadAccounts();
    this.loadLineItems();
  }

  private initForm(): void {
    this.lineItemForm = this.fb.group({
      name: ['', [Validators.required, Validators.maxLength(150)]],
      itemCode: ['', [Validators.maxLength(50)]],
      description: ['', [Validators.required, Validators.maxLength(1000)]],
      quantity: [1, [Validators.required, Validators.min(1)]],
      unitAmount: [0, [Validators.required, Validators.min(0)]],
      accountCode: ['400', [Validators.required]],
    });
  }

  isAllowedManageRole(rawRole?: string | null): boolean {
    const normalized = (rawRole || '').trim().toUpperCase().replace(/^ROLE_/, '');
    return LineItemConfigurations.MANAGE_ALLOWED_ROLES.has(normalized);
  }

  resolvePermissions(): void {
    this.isCheckingPermission = true;
    forkJoin({
      org: this.organizationService.getCurrentOrganization().pipe(catchError(() => of(null))),
      user: this.userService.getAuthenticatedUserDetails().pipe(catchError(() => of(null))),
    }).subscribe(({ org, user }) => {
      this.isCheckingPermission = false;
      const orgData = org && org.success && 'data' in org ? (org.data as CurrentOrganizationResponse) : null;
      const userData = user && user.success && 'data' in user ? (user.data as PrincipalDetailsResponse) : null;

      if (orgData?.organizationId && userData?.organizationAffiliation?.organizations) {
        const match = userData.organizationAffiliation.organizations.find(
          (o) => o.organizationId === orgData.organizationId
        );
        const normalized = (match?.role || '').trim().toUpperCase().replace(/^ROLE_/, '');
        this.currentUserRole = normalized || null;
        this.canManageLineItems = this.isAllowedManageRole(normalized);
      } else {
        this.canManageLineItems = false;
      }
      this.cdr.markForCheck();
    });
  }

  loadAccounts(): void {
    this.accountService.getAllAccounts().subscribe({
      next: (res) => {
        if (res.success && Array.isArray(res.data) && res.data.length > 0) {
          const active = res.data.filter((a) => a.status !== 'ARCHIVED');
          if (active.length > 0) {
            this.accountOptions = active.map((a) => ({
              code: a.code,
              name: a.accountName,
              label: `${a.accountName} (${a.code})`,
            }));
            this.cdr.markForCheck();
          }
        }
      },
      error: () => {
        // Retain fallback accountOptions
      },
    });
  }

  loadLineItems(): void {
    this.isLoading = true;
    this.lineItemService.getAll().subscribe({
      next: (res) => {
        this.isLoading = false;
        if (res.success && Array.isArray(res.data)) {
          this.lineItems = res.data.map((item) => ({
            ...item,
            quantity: Number(item.quantity) || 1,
            unitAmount: Number(item.unitAmount) || 0,
          }));
        } else {
          this.lineItems = [];
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoading = false;
        this.lineItems = [];
        const msg = err.error?.message || 'Failed to load predefined line items.';
        this.messageService.add({
          severity: 'error',
          summary: 'Error',
          detail: msg,
          life: 3500,
        });
        this.cdr.markForCheck();
      },
    });
  }

  get filteredItems(): CatalogLineItem[] {
    const q = this.searchQuery.trim().toLowerCase();
    if (!q) {
      return this.lineItems;
    }
    return this.lineItems.filter((item) => {
      const code = (item.itemCode || '').toLowerCase();
      const name = (item.name || '').toLowerCase();
      const desc = (item.description || '').toLowerCase();
      const accCode = (item.accountCode || '').toLowerCase();
      const accName = (item.accountName || '').toLowerCase();
      return (
        name.includes(q) ||
        code.includes(q) ||
        desc.includes(q) ||
        accCode.includes(q) ||
        accName.includes(q)
      );
    });
  }

  get tableData(): CatalogLineItem[] {
    return this.isLoading ? this.skeletonRows : this.filteredItems;
  }

  getAccountDisplay(item: CatalogLineItem): string {
    if (item.accountName) {
      return `${item.accountName} (${item.accountCode})`;
    }
    const found = this.accountOptions.find((a) => a.code === item.accountCode);
    return found ? found.label : item.accountCode;
  }

  openCreateDialog(): void {
    if (!this.canManageLineItems) {
      return;
    }
    this.editingItem = null;
    const defaultAccount = this.accountOptions[0]?.code || '400';
    this.lineItemForm.reset({
      name: '',
      itemCode: '',
      description: '',
      quantity: 1,
      unitAmount: 0,
      accountCode: defaultAccount,
    });
    this.showFormDialog = true;
  }

  openEditDialog(item: CatalogLineItem): void {
    if (!this.canManageLineItems) {
      return;
    }
    this.editingItem = item;
    if (
      item.accountCode &&
      !this.accountOptions.some((a) => a.code === item.accountCode)
    ) {
      this.accountOptions = [
        ...this.accountOptions,
        {
          code: item.accountCode,
          name: item.accountName || item.accountCode,
          label: item.accountName
            ? `${item.accountName} (${item.accountCode})`
            : item.accountCode,
        },
      ];
    }
    this.lineItemForm.reset({
      name: item.name,
      itemCode: item.itemCode || '',
      description: item.description,
      quantity: Number(item.quantity) || 1,
      unitAmount: Number(item.unitAmount) || 0,
      accountCode: item.accountCode,
    });
    this.showFormDialog = true;
  }

  closeFormDialog(): void {
    if (this.isSaving) {
      return;
    }
    this.showFormDialog = false;
    this.editingItem = null;
  }

  saveLineItem(): void {
    if (!this.canManageLineItems) {
      return;
    }
    if (this.lineItemForm.invalid) {
      this.lineItemForm.markAllAsTouched();
      return;
    }

    const raw = this.lineItemForm.getRawValue();
    const trimmedName = (raw.name || '').trim();
    const trimmedDesc = (raw.description || '').trim();
    const trimmedCode = (raw.itemCode || '').trim();

    if (!trimmedName || !trimmedDesc) {
      this.lineItemForm.markAllAsTouched();
      this.messageService.add({
        severity: 'warn',
        summary: 'Validation Error',
        detail: 'Item name and description cannot be blank.',
        life: 3000,
      });
      return;
    }

    const payload: CatalogLineItemRequest = {
      name: trimmedName,
      itemCode: trimmedCode ? trimmedCode : null,
      description: trimmedDesc,
      quantity: Math.max(1, Number(raw.quantity) || 1),
      unitAmount: Math.max(0, Number(raw.unitAmount) || 0),
      accountCode: raw.accountCode,
    };

    this.isSaving = true;
    const req$ = this.editingItem
      ? this.lineItemService.update(this.editingItem.id, payload)
      : this.lineItemService.create(payload);

    req$.subscribe({
      next: (res) => {
        this.isSaving = false;
        if (res.success && res.data) {
          const saved: CatalogLineItem = {
            ...res.data,
            quantity: Number(res.data.quantity) || 1,
            unitAmount: Number(res.data.unitAmount) || 0,
          };
          if (this.editingItem) {
            this.lineItems = this.lineItems
              .map((li) => (li.id === saved.id ? saved : li))
              .sort((a, b) => a.name.localeCompare(b.name));
          } else {
            this.lineItems = [...this.lineItems, saved].sort((a, b) =>
              a.name.localeCompare(b.name)
            );
          }
          this.showFormDialog = false;
          this.editingItem = null;
          this.messageService.add({
            severity: 'success',
            summary: 'Success',
            detail: res.message || 'Predefined line item saved successfully.',
            life: 3000,
          });
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isSaving = false;
        if (err?.status === 403) {
          this.canManageLineItems = false;
          this.showFormDialog = false;
        }
        const msg =
          err.error?.message || err.message || 'Failed to save predefined line item.';
        this.messageService.add({
          severity: 'error',
          summary: 'Save Failed',
          detail: msg,
          life: 4000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  confirmDelete(item: CatalogLineItem): void {
    if (!this.canManageLineItems) {
      return;
    }
    this.itemToDelete = item;
    this.showDeleteDialog = true;
  }

  closeDeleteDialog(): void {
    if (this.isDeleting) {
      return;
    }
    this.showDeleteDialog = false;
    this.itemToDelete = null;
  }

  executeDelete(): void {
    if (!this.itemToDelete || !this.canManageLineItems) {
      return;
    }
    const targetId = this.itemToDelete.id;
    this.isDeleting = true;
    this.lineItemService.delete(targetId).subscribe({
      next: (res) => {
        this.isDeleting = false;
        this.showDeleteDialog = false;
        this.itemToDelete = null;
        this.lineItems = this.lineItems.filter((li) => li.id !== targetId);
        this.messageService.add({
          severity: 'success',
          summary: 'Deleted',
          detail: res.message || 'Predefined line item deleted successfully.',
          life: 3000,
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isDeleting = false;
        if (err?.status === 403) {
          this.canManageLineItems = false;
          this.showDeleteDialog = false;
        }
        const msg =
          err.error?.message || err.message || 'Failed to delete predefined line item.';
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
}
