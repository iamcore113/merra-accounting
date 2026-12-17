import { Component, ElementRef, EventEmitter, HostListener, Output, OnInit, ChangeDetectorRef, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';
import { Router, RouterModule } from '@angular/router';
import { OrganizationService } from '../../services/organization-service';
import { LocalStorageService } from '../../services/local-storage-service';
import { NotificationBellComponent } from '../notification-bell/notification-bell';

@Component({
  selector: 'app-main-header',
  standalone: true,
  imports: [CommonModule, RouterModule, ButtonModule, TooltipModule, NotificationBellComponent],
  templateUrl: './main-header.html',
  styleUrl: './main-header.scss',
})
export class MainHeader implements OnInit {
  private readonly organizationService = inject(OrganizationService);
  private readonly localStorage = inject(LocalStorageService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);
  isMenuOpen = false;
  currentOrgName = 'Loading...';
  orgInitial = 'M';
  @Output() readonly menuToggle = new EventEmitter<void>();

  ngOnInit(): void {
    this.loadCurrentOrganization();
  }

  loadCurrentOrganization(): void {
    if (!this.localStorage.getItem('access_token') && this.localStorage.getItem('pending_invitation_token')) {
      const pendingName = this.localStorage.getItem('pending_invitation_org_name') || 'My Organization';
      this.currentOrgName = pendingName;
      this.orgInitial = pendingName.charAt(0).toUpperCase();
      this.cdr.markForCheck();
      return;
    }

    this.organizationService.getCurrentOrganization().subscribe({
      next: (res: any) => {
        if (res && res.success && res.data) {
          const orgData = res.data;
          const name = orgData.names?.displayName || orgData.displayName || orgData.name;
          if (name) {
            queueMicrotask(() => {
              this.currentOrgName = name;
              this.orgInitial = name.charAt(0).toUpperCase();
              this.cdr.markForCheck();
            });
          }
        }
      },
      error: (err) => {
        if (err?.status === 404) {
          this.router.navigate(['/select-organization']);
          return;
        }
        queueMicrotask(() => {
          this.currentOrgName = 'My Organization';
          this.orgInitial = 'M';
          this.cdr.markForCheck();
        });
      }
    });
  }

  onHamburgerClick(): void {
    this.menuToggle.emit();
  }

  constructor(private readonly elementRef: ElementRef<HTMLElement>) {}

  toggleMenu(): void {
    this.isMenuOpen = !this.isMenuOpen;
  }

  closeMenu(): void {
    this.isMenuOpen = false;
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    const target = event.target as Node | null;
    if (!target) {
      return;
    }

    if (!this.elementRef.nativeElement.contains(target)) {
      this.closeMenu();
    }
  }
}
