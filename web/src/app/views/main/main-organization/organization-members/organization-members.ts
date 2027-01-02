import { ChangeDetectorRef, Component, OnInit, ViewEncapsulation, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterModule } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DrawerModule } from 'primeng/drawer';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { SkeletonModule } from 'primeng/skeleton';
import { TooltipModule } from 'primeng/tooltip';
import { MessageService } from 'primeng/api';
import { forkJoin } from 'rxjs';

import { OrganizationService } from '../../../../shared/services/organization-service';
import { UserService } from '../../../../shared/services/user-service';
import { isOrganizationMemberManagerRole } from '../../../../shared/guards/organization-members-guard';
import {
  CurrentOrganizationResponse,
  OrganizationMemberResponse,
  PrincipalDetailsResponse,
} from '../../../../shared/models/organization';
import { ORGANIZATION_INVITATION_ROLES } from '../../../../shared/models/invitation';
import { Config } from '../../../../shared/models/api_response';

export type MemberStatusFilter = 'ALL' | 'ACTIVE' | 'PENDING';

@Component({
  selector: 'app-organization-members',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    ButtonModule,
    DrawerModule,
    InputTextModule,
    SelectModule,
    SkeletonModule,
    TooltipModule,
  ],
  templateUrl: './organization-members.html',
  styleUrl: './organization-members.scss',
  encapsulation: ViewEncapsulation.None,
})
export class OrganizationMembers implements OnInit {
  private readonly organizationService = inject(OrganizationService);
  private readonly userService = inject(UserService);
  private readonly router = inject(Router);
  private readonly messageService = inject(MessageService);
  private readonly cdr = inject(ChangeDetectorRef);

  readonly invitationRoles = ORGANIZATION_INVITATION_ROLES;

  currentOrganization: CurrentOrganizationResponse | null = null;
  currentUserId: string | null = null;
  currentUserEmail: string | null = null;
  currentUserOrgRole: string | null = null;

  canManageMembers = false;
  isCheckingPermission = true;
  isLoadingMembers = false;

  organizationMembers: OrganizationMemberResponse[] = [];
  memberSearch = '';
  memberStatusFilter: MemberStatusFilter = 'ALL';
  memberRoleSelections: Record<string, string> = {};
  updatingMemberRoleIds: Record<string, boolean> = {};
  removingMemberIds: Record<string, boolean> = {};

  showRemoveMemberDrawer = false;
  memberToRemove: OrganizationMemberResponse | null = null;
  isRemovingSelectedMember = false;

  ngOnInit(): void {
    this.verifyAccessAndLoad();
  }

  verifyAccessAndLoad(): void {
    this.isCheckingPermission = true;
    forkJoin({
      orgRes: this.organizationService.getCurrentOrganization(),
      userRes: this.userService.getAuthenticatedUserDetails(),
    }).subscribe({
      next: ({ orgRes, userRes }) => {
        this.isCheckingPermission = false;
        const currentOrg =
          orgRes?.success && 'data' in orgRes && orgRes.data
            ? (orgRes.data as CurrentOrganizationResponse)
            : null;
        const details =
          userRes?.success && 'data' in userRes && userRes.data
            ? (userRes.data as PrincipalDetailsResponse)
            : null;

        this.currentOrganization = currentOrg;
        this.currentUserId = details?.id || null;
        this.currentUserEmail = details?.email || null;

        const match = currentOrg
          ? details?.organizationAffiliation?.organizations?.find(
              (org) => org.organizationId === currentOrg.organizationId
            )
          : undefined;
        const normalized = (match?.role || '').trim().toUpperCase().replace(/^ROLE_/, '');
        this.currentUserOrgRole = normalized || null;
        this.canManageMembers = isOrganizationMemberManagerRole(normalized);

        if (this.canManageMembers) {
          this.loadOrganizationMembers();
        } else {
          this.router.navigate(['/main/organization']);
        }
        this.cdr.markForCheck();
      },
      error: () => {
        this.isCheckingPermission = false;
        this.canManageMembers = false;
        this.router.navigate(['/main/organization']);
        this.cdr.markForCheck();
      },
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
          this.router.navigate(['/main/organization']);
        }
        this.cdr.markForCheck();
      },
    });
  }

  get activeMembersCount(): number {
    return this.organizationMembers.filter((m) => m.status !== 'PENDING').length;
  }

  get pendingMembersCount(): number {
    return this.organizationMembers.filter((m) => m.status === 'PENDING').length;
  }

  setStatusFilter(filter: MemberStatusFilter): void {
    this.memberStatusFilter = filter;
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
    let list = this.organizationMembers;
    if (this.memberStatusFilter === 'ACTIVE') {
      list = list.filter((m) => m.status !== 'PENDING');
    } else if (this.memberStatusFilter === 'PENDING') {
      list = list.filter((m) => m.status === 'PENDING');
    }

    const q = this.memberSearch.trim().toLowerCase();
    if (!q) {
      return list;
    }
    return list.filter((m) => {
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
        const updated =
          res.success && 'data' in res && res.data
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
          life: 3000,
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.updatingMemberRoleIds[member.id] = false;
        this.memberRoleSelections[member.id] = previousRole;
        if (err?.status === 403) {
          this.canManageMembers = false;
          this.router.navigate(['/main/organization']);
        }
        this.messageService.add({
          severity: 'error',
          summary: 'Role Update Failed',
          detail: err?.error?.message || 'Could not update member role.',
          life: 4000,
        });
        this.cdr.markForCheck();
      },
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
        this.messageService.add({
          severity: 'success',
          summary: 'Member Removed',
          detail: `${displayName} has been removed from the organization.`,
          life: 3000,
        });
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.removingMemberIds[member.id] = false;
        this.isRemovingSelectedMember = false;
        if (err?.status === 403) {
          this.canManageMembers = false;
          this.router.navigate(['/main/organization']);
        }
        this.messageService.add({
          severity: 'error',
          summary: 'Removal Failed',
          detail: err?.error?.message || 'Could not remove organization member.',
          life: 4000,
        });
        this.cdr.markForCheck();
      },
    });
  }

  backToProfile(): void {
    this.router.navigate(['/main/organization']);
  }

  navigateToSettings(category?: string): void {
    if (category) {
      this.router.navigate(['/main/organization/settings'], { queryParams: { category } });
    } else {
      this.router.navigate(['/main/organization/settings']);
    }
  }
}
