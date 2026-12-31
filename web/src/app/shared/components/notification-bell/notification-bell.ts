import {
  ChangeDetectorRef,
  Component,
  ElementRef,
  HostListener,
  Input,
  OnDestroy,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { TooltipModule } from 'primeng/tooltip';
import { ButtonModule } from 'primeng/button';
import { NotificationService } from '../../services/notification-service';
import { LocalStorageService } from '../../services/local-storage-service';
import { NotificationItem, NotificationType } from '../../models/notifications';

@Component({
  selector: 'app-notification-bell',
  standalone: true,
  imports: [CommonModule, TooltipModule, ButtonModule, DatePipe],
  templateUrl: './notification-bell.html',
  styleUrl: './notification-bell.scss',
})
export class NotificationBellComponent implements OnInit, OnDestroy {
  private readonly notificationService = inject(NotificationService);
  private readonly localStorage = inject(LocalStorageService);
  private readonly elementRef = inject(ElementRef<HTMLElement>);
  private readonly cdr = inject(ChangeDetectorRef);

  @Input() showOrgTab = true;

  readonly isOpen = signal(false);
  readonly activeScope = signal<'ALL' | 'USER' | 'ORGANIZATION'>('ALL');
  readonly unreadOnly = signal(false);
  readonly notifications = this.notificationService.notifications;
  readonly unreadCount = this.notificationService.unreadCount;
  readonly isLoading = this.notificationService.isLoading;

  readonly badgeLabel = computed(() => {
    const count = this.unreadCount();
    if (count <= 0) return '';
    return count > 99 ? '99+' : String(count);
  });

  private pollTimer: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    if (!this.hasAccessToken()) {
      return;
    }
    this.loadNotifications();
    this.pollTimer = setInterval(() => {
      if (this.hasAccessToken()) {
        this.notificationService.refreshUnreadCount().subscribe({ error: () => {} });
      }
    }, 60_000);
  }

  ngOnDestroy(): void {
    if (this.pollTimer) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
  }

  toggleDropdown(): void {
    const next = !this.isOpen();
    this.isOpen.set(next);
    if (next && this.hasAccessToken()) {
      this.loadNotifications();
    }
  }

  closeDropdown(): void {
    this.isOpen.set(false);
  }

  setScope(scope: 'ALL' | 'USER' | 'ORGANIZATION'): void {
    this.activeScope.set(scope);
    this.loadNotifications();
  }

  toggleUnreadOnly(): void {
    this.unreadOnly.update((v) => !v);
    this.loadNotifications();
  }

  loadNotifications(): void {
    if (!this.hasAccessToken()) {
      return;
    }
    const scope = this.showOrgTab ? this.activeScope() : 'USER';
    this.notificationService
      .getNotifications(scope, this.unreadOnly(), 0, 20)
      .subscribe({
        next: () => this.cdr.markForCheck(),
        error: () => this.cdr.markForCheck(),
      });
  }

  markRead(item: NotificationItem, event?: Event): void {
    event?.stopPropagation();
    if (item.read) {
      return;
    }
    this.notificationService.markAsRead(item.id).subscribe({
      next: () => this.cdr.markForCheck(),
      error: () => this.cdr.markForCheck(),
    });
  }

  markAllRead(): void {
    const scope = this.showOrgTab ? this.activeScope() : 'USER';
    this.notificationService.markAllAsRead(scope).subscribe({
      next: () => this.cdr.markForCheck(),
      error: () => this.cdr.markForCheck(),
    });
  }

  dismiss(item: NotificationItem, event: Event): void {
    event.stopPropagation();
    this.notificationService.dismissNotification(item.id).subscribe({
      next: () => this.cdr.markForCheck(),
      error: () => this.cdr.markForCheck(),
    });
  }

  getIconForType(type: NotificationType): string {
    switch (type) {
      case 'ACCOUNT_SETUP_COMPLETED':
        return 'pi-user-check';
      case 'ORGANIZATION_CREATED':
        return 'pi-building';
      case 'ORGANIZATION_INVITATION':
        return 'pi-envelope';
      case 'ORGANIZATION_MEMBER_REMOVED':
        return 'pi-user-minus';
      case 'ORGANIZATION_ROLE_CHANGED':
        return 'pi-shield';
      case 'INVOICE_REMINDER':
        return 'pi-receipt';
      default:
        return 'pi-bell';
    }
  }

  formatRelativeTime(isoDate: string): string {
    if (!isoDate) return '';
    const date = new Date(isoDate);
    if (Number.isNaN(date.getTime())) return '';
    const diffMs = Date.now() - date.getTime();
    const diffMin = Math.floor(diffMs / 60_000);
    if (diffMin < 1) return 'Just now';
    if (diffMin < 60) return `${diffMin}m ago`;
    const diffHr = Math.floor(diffMin / 60);
    if (diffHr < 24) return `${diffHr}h ago`;
    const diffDays = Math.floor(diffHr / 24);
    if (diffDays < 7) return `${diffDays}d ago`;
    return date.toLocaleDateString();
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    const target = event.target as Node | null;
    if (target && !this.elementRef.nativeElement.contains(target)) {
      this.closeDropdown();
    }
  }

  private hasAccessToken(): boolean {
    return !!this.localStorage.getItem('access_token');
  }
}
