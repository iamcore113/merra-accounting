import { Component, OnInit, OnDestroy, ChangeDetectorRef, ElementRef, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { TagModule } from 'primeng/tag';
import { IconFieldModule } from 'primeng/iconfield';
import { InputIconModule } from 'primeng/inputicon';
import { TooltipModule } from 'primeng/tooltip';
import { SkeletonModule } from 'primeng/skeleton';
import { InvoiceService } from '../../../../shared/services/invoice-service';
import { InvoiceListItem } from '../../../../shared/models/invoice';
import {
  InvoicePreview,
  InvoicePreviewData,
  mapInvoiceDetailToPreviewData,
} from '../invoice-preview/invoice-preview';

export type InvoiceTypeFilter = 'ALL' | 'CUSTOMER' | 'SUPPLIER';

export interface InvoiceItem {
  id: string;
  invoiceNumber: string;
  type: 'CUSTOMER' | 'SUPPLIER';
  contactName: string;
  contactType?: 'CT' | 'SP' | 'BT';
  issueDate: string;
  dueDate: string;
  status: 'DRAFT' | 'APPROVED' | 'PAID' | 'VOIDED' | 'SUBMITTED' | 'AUTHORISED';
  totalAmount: number;
}

@Component({
  selector: 'app-list-invoice',
  standalone: true,
  imports: [
    CommonModule,
    RouterModule,
    FormsModule,
    TableModule,
    ButtonModule,
    InputTextModule,
    TagModule,
    IconFieldModule,
    InputIconModule,
    TooltipModule,
    SkeletonModule,
    InvoicePreview,
  ],
  templateUrl: './list-invoice.html',
  styleUrl: './list-invoice.scss',
})
export class ListInvoice implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly invoiceService = inject(InvoiceService);
  private readonly cdr = inject(ChangeDetectorRef);

  @ViewChild('previewPopover') previewPopover?: ElementRef<HTMLDivElement>;

  hoveredInvoiceId: string | null = null;
  hoveredPreviewData?: InvoicePreviewData;
  isPreviewLoading = false;
  isPreviewOpen = false;
  previewPlacement: 'top' | 'bottom' = 'top';
  popoverTop = 0;
  popoverLeft = 0;
  arrowLeft = 180;

  private readonly previewCache = new Map<string, InvoicePreviewData>();
  private openTimer: ReturnType<typeof setTimeout> | null = null;
  private closeTimer: ReturnType<typeof setTimeout> | null = null;
  private activePreviewSub?: Subscription;

  selectedType: InvoiceTypeFilter = 'ALL';
  selectedStatus = 'ALL';
  searchQuery = '';
  selectedInvoices: InvoiceItem[] = [];
  isLoading = true;

  allInvoices: InvoiceItem[] = [];

  readonly skeletonRows: InvoiceItem[] = Array.from({ length: 5 }, (_, i) => ({
    id: `skeleton-${i}`,
    invoiceNumber: '',
    type: 'CUSTOMER',
    contactName: '',
    issueDate: '',
    dueDate: '',
    status: 'DRAFT',
    totalAmount: 0,
  }));

  ngOnInit(): void {
    this.route.queryParams.subscribe((params) => {
      if (params['type']) {
        const t = params['type'].toUpperCase();
        if (['CUSTOMER', 'SUPPLIER', 'ALL'].includes(t)) {
          this.selectedType = t as InvoiceTypeFilter;
        }
      }
      if (params['status']) {
        const s = params['status'].toUpperCase();
        if (['DRAFT', 'APPROVED', 'PAID', 'VOIDED', 'ALL'].includes(s)) {
          this.selectedStatus = s;
        }
      }
    });

    this.loadInvoices();
  }

  loadInvoices(): void {
    this.isLoading = true;
    this.invoiceService.getAllInvoices().subscribe({
      next: (res) => {
        this.isLoading = false;
        if (res.success && res.data) {
          this.allInvoices = res.data.map((item: InvoiceListItem) => ({
            id: item.id,
            invoiceNumber: item.invoiceNumber,
            type: item.type,
            contactName: item.contactName,
            contactType: item.contactType,
            issueDate: item.issueDate,
            dueDate: item.dueDate,
            status: item.status,
            totalAmount: Number(item.totalAmount) || 0,
          }));
        } else {
          this.allInvoices = [];
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.isLoading = false;
        console.error('Failed to load invoices:', err);
        this.allInvoices = [];
        this.cdr.markForCheck();
      }
    });
  }

  get allCount(): number {
    return this.allInvoices.length;
  }

  get customerCount(): number {
    return this.allInvoices.filter((inv) => inv.type === 'CUSTOMER').length;
  }

  get supplierCount(): number {
    return this.allInvoices.filter((inv) => inv.type === 'SUPPLIER').length;
  }

  get filteredInvoices(): InvoiceItem[] {
    return this.allInvoices.filter((inv) => {
      const matchType =
        this.selectedType === 'ALL' || inv.type === this.selectedType;

      let matchStatus = true;
      if (this.selectedStatus !== 'ALL') {
        if (this.selectedStatus === 'APPROVED') {
          matchStatus = inv.status === 'APPROVED' || inv.status === 'AUTHORISED';
        } else {
          matchStatus = inv.status === this.selectedStatus;
        }
      }

      const matchSearch =
        !this.searchQuery.trim() ||
        inv.invoiceNumber.toLowerCase().includes(this.searchQuery.toLowerCase()) ||
        inv.contactName.toLowerCase().includes(this.searchQuery.toLowerCase());
      return matchType && matchStatus && matchSearch;
    });
  }

  get tableData(): InvoiceItem[] {
    return this.isLoading ? this.skeletonRows : this.filteredInvoices;
  }

  setType(type: InvoiceTypeFilter): void {
    this.selectedType = type;
  }

  setStatus(status: string): void {
    this.selectedStatus = status;
  }

  getTypeTagSeverity(type: 'CUSTOMER' | 'SUPPLIER'): 'success' | 'warn' {
    return type === 'CUSTOMER' ? 'success' : 'warn';
  }

  getTypeLabel(type: 'CUSTOMER' | 'SUPPLIER'): string {
    return type === 'CUSTOMER' ? 'Customer' : 'Supplier';
  }

  getStatusSeverity(status: string): 'secondary' | 'info' | 'success' | 'warn' | 'danger' | 'contrast' {
    switch (status) {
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

  ngOnDestroy(): void {
    this.clearPreviewTimers();
    this.activePreviewSub?.unsubscribe();
  }

  onPreviewHoverStart(event: Event, inv: InvoiceItem): void {
    const trigger = event.currentTarget as HTMLElement | null;
    if (!trigger) {
      return;
    }

    if (this.closeTimer) {
      clearTimeout(this.closeTimer);
      this.closeTimer = null;
    }
    if (this.openTimer) {
      clearTimeout(this.openTimer);
      this.openTimer = null;
    }

    const delay = this.isPreviewOpen ? 0 : 150;
    this.openTimer = setTimeout(() => {
      this.openTimer = null;
      this.showInvoicePreview(trigger, inv);
    }, delay);
  }

  onPreviewHoverEnd(): void {
    if (this.openTimer) {
      clearTimeout(this.openTimer);
      this.openTimer = null;
    }
    this.schedulePreviewClose();
  }

  onPopoverMouseEnter(): void {
    if (this.closeTimer) {
      clearTimeout(this.closeTimer);
      this.closeTimer = null;
    }
  }

  onPopoverMouseLeave(): void {
    this.schedulePreviewClose();
  }

  onPopoverToggle(event: Event): void {
    const toggleEvent = event as ToggleEvent;
    if (toggleEvent.newState === 'closed') {
      this.isPreviewOpen = false;
      this.hoveredInvoiceId = null;
      this.cdr.markForCheck();
    }
  }

  hideInvoicePreview(): void {
    this.clearPreviewTimers();
    this.activePreviewSub?.unsubscribe();
    this.isPreviewOpen = false;
    this.hoveredInvoiceId = null;

    const popoverEl = this.previewPopover?.nativeElement;
    if (popoverEl) {
      try {
        if (popoverEl.matches(':popover-open')) {
          popoverEl.hidePopover();
        }
      } catch {
        // Fallback when native popover API is unavailable
      }
    }
    this.cdr.markForCheck();
  }

  private schedulePreviewClose(): void {
    if (this.closeTimer) {
      clearTimeout(this.closeTimer);
    }
    this.closeTimer = setTimeout(() => {
      this.closeTimer = null;
      this.hideInvoicePreview();
    }, 150);
  }

  private clearPreviewTimers(): void {
    if (this.openTimer) {
      clearTimeout(this.openTimer);
      this.openTimer = null;
    }
    if (this.closeTimer) {
      clearTimeout(this.closeTimer);
      this.closeTimer = null;
    }
  }

  private showInvoicePreview(trigger: HTMLElement, inv: InvoiceItem): void {
    this.hoveredInvoiceId = inv.id;
    this.positionPreviewPopover(trigger);

    const cached = this.previewCache.get(inv.id);
    if (cached) {
      this.hoveredPreviewData = cached;
      this.isPreviewLoading = false;
    } else {
      this.hoveredPreviewData = undefined;
      this.isPreviewLoading = true;
      this.activePreviewSub?.unsubscribe();
      this.activePreviewSub = this.invoiceService.getInvoiceById(inv.id).subscribe({
        next: (res) => {
          const data =
            res.success && res.data
              ? mapInvoiceDetailToPreviewData(res.data)
              : this.buildFallbackPreviewData(inv);
          this.previewCache.set(inv.id, data);
          if (this.hoveredInvoiceId === inv.id) {
            this.hoveredPreviewData = data;
            this.isPreviewLoading = false;
            this.cdr.markForCheck();
          }
        },
        error: () => {
          const fallback = this.buildFallbackPreviewData(inv);
          if (this.hoveredInvoiceId === inv.id) {
            this.hoveredPreviewData = fallback;
            this.isPreviewLoading = false;
            this.cdr.markForCheck();
          }
        },
      });
    }

    this.isPreviewOpen = true;
    this.cdr.markForCheck();

    const popoverEl = this.previewPopover?.nativeElement;
    if (popoverEl) {
      try {
        if (!popoverEl.matches(':popover-open')) {
          popoverEl.showPopover();
        }
      } catch {
        // Fallback handled by [class.is-open]="isPreviewOpen"
      }
    }
  }

  private positionPreviewPopover(trigger: HTMLElement): void {
    const rect = trigger.getBoundingClientRect();
    const popoverWidth = 396;
    const popoverHeight = 496;
    const gap = 12;
    const margin = 12;

    const spaceAbove = rect.top - margin;
    const spaceBelow = window.innerHeight - rect.bottom - margin;

    if (spaceAbove >= popoverHeight || spaceAbove >= spaceBelow) {
      this.previewPlacement = 'top';
      this.popoverTop = Math.max(margin, rect.top - popoverHeight - gap);
    } else {
      this.previewPlacement = 'bottom';
      this.popoverTop = Math.min(
        window.innerHeight - popoverHeight - margin,
        rect.bottom + gap
      );
    }

    const triggerCenterX = rect.left + rect.width / 2;
    const unclampedLeft = triggerCenterX - popoverWidth / 2;
    this.popoverLeft = Math.max(
      margin,
      Math.min(window.innerWidth - popoverWidth - margin, unclampedLeft)
    );
    this.arrowLeft = Math.max(
      24,
      Math.min(popoverWidth - 24, triggerCenterX - this.popoverLeft)
    );
  }

  private buildFallbackPreviewData(inv: InvoiceItem): InvoicePreviewData {
    return {
      id: inv.id,
      invoiceNumber: inv.invoiceNumber,
      organizationName: 'Current Organization',
      type: inv.type === 'CUSTOMER' ? 'CUSTOMER_INVOICE' : 'SUPPLIER_INVOICE',
      contactName: inv.contactName,
      contactTypeInitials: inv.contactType,
      date: inv.issueDate,
      dueDate: inv.dueDate,
      status: inv.status,
      currencySymbol: '$',
      lineItems: [],
      subTotal: inv.totalAmount,
      totalTax: 0,
      grandTotal: inv.totalAmount,
    };
  }
}
