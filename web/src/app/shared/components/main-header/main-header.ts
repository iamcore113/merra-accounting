import { Component, ElementRef, EventEmitter, HostListener, Output, OnInit, OnDestroy, ChangeDetectorRef, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';
import { Router, RouterModule } from '@angular/router';
import { Subscription } from 'rxjs';
import { OrganizationService } from '../../services/organization-service';
import { UserService } from '../../services/user-service';
import { LocalStorageService } from '../../services/local-storage-service';
import { isOrganizationMemberManagerRole } from '../../guards/organization-members-guard';
import { PrincipalDetailsResponse } from '../../models/organization';
import { NotificationBellComponent } from '../notification-bell/notification-bell';

@Component({
  selector: 'app-main-header',
  standalone: true,
  imports: [CommonModule, RouterModule, ButtonModule, TooltipModule, NotificationBellComponent],
  templateUrl: './main-header.html',
  styleUrl: './main-header.scss',
})
export class MainHeader implements OnInit, OnDestroy {
  private readonly organizationService = inject(OrganizationService);
  private readonly userService = inject(UserService, { optional: true });
  private readonly localStorage = inject(LocalStorageService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);
  private profileImageSub?: Subscription;
  isMenuOpen = false;
  isSettingsMenuOpen = false;
  isInvoiceSubMenuOpen = false;
  isOrgSubMenuOpen = false;
  canManageMembers = false;
  currentOrgName = 'Loading...';
  orgInitial = 'M';
  orgLogoUrl: string | null = null;
  @ViewChild('settingsButton') settingsButton?: ElementRef<HTMLButtonElement>;
  @Output() readonly menuToggle = new EventEmitter<void>();

  ngOnInit(): void {
    this.loadCurrentOrganization();
    this.profileImageSub = this.organizationService.profileImageUpdated$?.subscribe(() => {
      this.loadOrganizationLogo();
    });
  }

  ngOnDestroy(): void {
    this.profileImageSub?.unsubscribe();
    this.revokeOrgLogoUrl();
  }

  loadCurrentOrganization(): void {
    if (!this.localStorage.getItem('access_token') && this.localStorage.getItem('pending_invitation_token')) {
      const pendingName = this.localStorage.getItem('pending_invitation_org_name') || 'My Organization';
      this.currentOrgName = pendingName;
      this.orgInitial = pendingName.charAt(0).toUpperCase();
      this.cdr.markForCheck();
      return;
    }

    this.loadOrganizationLogo();

    this.organizationService.getCurrentOrganization().subscribe({
      next: (res: any) => {
        if (res && res.success && res.data) {
          const orgData = res.data;
          const name = orgData.names?.displayName || orgData.displayName || orgData.name;
          if (orgData.organizationId) {
            this.loadMemberManagementAccess(orgData.organizationId);
          }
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

  private loadMemberManagementAccess(organizationId: string): void {
    if (!this.userService?.getAuthenticatedUserDetails) {
      return;
    }
    this.userService.getAuthenticatedUserDetails().subscribe({
      next: (res: any) => {
        if (res?.success && res?.data) {
          const details = res.data as PrincipalDetailsResponse;
          const match = details.organizationAffiliation?.organizations?.find(
            (org) => org.organizationId === organizationId
          );
          this.canManageMembers = isOrganizationMemberManagerRole(match?.role);
        } else {
          this.canManageMembers = false;
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.canManageMembers = false;
        this.cdr.markForCheck();
      }
    });
  }

  loadOrganizationLogo(): void {
    if (!this.organizationService.getProfileImage) {
      return;
    }

    this.organizationService.getProfileImage().subscribe({
      next: (blob: Blob) => {
        if (blob && blob.size > 0) {
          this.revokeOrgLogoUrl();
          this.orgLogoUrl = URL.createObjectURL(blob);
        } else {
          this.revokeOrgLogoUrl();
          this.orgLogoUrl = null;
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.revokeOrgLogoUrl();
        this.orgLogoUrl = null;
        this.cdr.markForCheck();
      }
    });
  }

  onOrgLogoError(): void {
    this.revokeOrgLogoUrl();
    this.orgLogoUrl = null;
    this.cdr.markForCheck();
  }

  private revokeOrgLogoUrl(): void {
    if (this.orgLogoUrl?.startsWith('blob:')) {
      URL.revokeObjectURL(this.orgLogoUrl);
    }
  }

  onHamburgerClick(): void {
    this.menuToggle.emit();
  }

  constructor(private readonly elementRef: ElementRef<HTMLElement>) {}

  toggleMenu(): void {
    this.isMenuOpen = !this.isMenuOpen;
    if (this.isMenuOpen) {
      this.isSettingsMenuOpen = false;
    } else {
      this.resetSubMenus();
    }
  }

  closeMenu(): void {
    this.isMenuOpen = false;
    this.resetSubMenus();
  }

  toggleSettingsMenu(): void {
    this.isSettingsMenuOpen = !this.isSettingsMenuOpen;
    if (this.isSettingsMenuOpen) {
      this.closeMenu();
    }
  }

  closeSettingsMenu(): void {
    this.isSettingsMenuOpen = false;
  }

  private resetSubMenus(): void {
    this.isInvoiceSubMenuOpen = false;
    this.isOrgSubMenuOpen = false;
  }

  toggleInvoiceSubMenu(event: Event): void {
    event.preventDefault();
    event.stopPropagation();
    this.isInvoiceSubMenuOpen = !this.isInvoiceSubMenuOpen;
  }

  toggleOrgSubMenu(event: Event): void {
    event.preventDefault();
    event.stopPropagation();
    this.isOrgSubMenuOpen = !this.isOrgSubMenuOpen;
  }

  @HostListener('document:keydown.escape')
  onEscapeKey(): void {
    if (this.isSettingsMenuOpen) {
      this.closeSettingsMenu();
      this.settingsButton?.nativeElement.focus();
      return;
    }

    if (this.isMenuOpen) {
      this.closeMenu();
    }
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    const target = event.target as Node | null;
    if (!target) {
      return;
    }

    if (!this.elementRef.nativeElement.contains(target)) {
      this.closeMenu();
      this.closeSettingsMenu();
    }
  }
}
