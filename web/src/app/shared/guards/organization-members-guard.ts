import { CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { catchError, forkJoin, map, of } from 'rxjs';
import { OrganizationService } from '../services/organization-service';
import { UserService } from '../services/user-service';
import { LocalStorageService } from '../services/local-storage-service';
import { CurrentOrganizationResponse, PrincipalDetailsResponse } from '../models/organization';

const ORGANIZATION_MEMBERS_MANAGER_ROLES = new Set([
  'ADMINISTRATOR',
  'CREATOR',
  'ADVISOR',
  'STANDARD',
]);

export function isOrganizationMemberManagerRole(rawRole?: string | null): boolean {
  const normalized = (rawRole || '').trim().toUpperCase().replace(/^ROLE_/, '');
  return ORGANIZATION_MEMBERS_MANAGER_ROLES.has(normalized);
}

export const organizationMembersGuard: CanActivateFn = () => {
  const organizationService = inject(OrganizationService);
  const userService = inject(UserService);
  const localStorage = inject(LocalStorageService);
  const router = inject(Router);

  const fallback = () => router.createUrlTree(['/main/organization']);

  const token = localStorage.getItem('access_token');
  if (!token) {
    return fallback();
  }

  return forkJoin({
    orgRes: organizationService.getCurrentOrganization(),
    userRes: userService.getAuthenticatedUserDetails(),
  }).pipe(
    map(({ orgRes, userRes }) => {
      if (!orgRes?.success || !('data' in orgRes) || !orgRes.data) {
        return fallback();
      }
      if (!userRes?.success || !('data' in userRes) || !userRes.data) {
        return fallback();
      }

      const currentOrg = orgRes.data as CurrentOrganizationResponse;
      const details = userRes.data as PrincipalDetailsResponse;
      const match = details.organizationAffiliation?.organizations?.find(
        (org) => org.organizationId === currentOrg.organizationId
      );

      return isOrganizationMemberManagerRole(match?.role) ? true : fallback();
    }),
    catchError(() => of(fallback()))
  );
};
