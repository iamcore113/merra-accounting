import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { firstValueFrom, Observable, of, throwError } from 'rxjs';
import {
  isOrganizationMemberManagerRole,
  organizationMembersGuard,
} from './organization-members-guard';
import { OrganizationService } from '../services/organization-service';
import { UserService } from '../services/user-service';
import { LocalStorageService } from '../services/local-storage-service';

describe('organizationMembersGuard', () => {
  let organizationServiceSpy: jasmine.SpyObj<OrganizationService>;
  let userServiceSpy: jasmine.SpyObj<UserService>;
  let localStorageSpy: jasmine.SpyObj<LocalStorageService>;
  let routerSpy: jasmine.SpyObj<Router>;
  const fallbackTree = { fallback: true } as unknown as UrlTree;

  const mockRoute = {} as ActivatedRouteSnapshot;
  const mockState = { url: '/main/organization/members' } as RouterStateSnapshot;

  const mockOrgResponse = {
    message: 'Success',
    success: true,
    response: 200,
    data: { organizationId: 'org-123' },
  };

  const makeUserResponse = (role: string) => ({
    message: 'Success',
    success: true,
    response: 200,
    data: {
      id: 'user-1',
      email: 'member@merra.com',
      organizationAffiliation: {
        count: 1,
        organizations: [
          { organizationId: 'org-123', organizationName: 'Merra', role },
        ],
      },
    },
  });

  beforeEach(() => {
    organizationServiceSpy = jasmine.createSpyObj('OrganizationService', ['getCurrentOrganization']);
    userServiceSpy = jasmine.createSpyObj('UserService', ['getAuthenticatedUserDetails']);
    localStorageSpy = jasmine.createSpyObj('LocalStorageService', ['getItem']);
    routerSpy = jasmine.createSpyObj('Router', ['createUrlTree']);

    localStorageSpy.getItem.and.returnValue('valid-jwt-token');
    organizationServiceSpy.getCurrentOrganization.and.returnValue(of(mockOrgResponse as any));
    routerSpy.createUrlTree.and.returnValue(fallbackTree);

    TestBed.configureTestingModule({
      providers: [
        { provide: OrganizationService, useValue: organizationServiceSpy },
        { provide: UserService, useValue: userServiceSpy },
        { provide: LocalStorageService, useValue: localStorageSpy },
        { provide: Router, useValue: routerSpy },
      ],
    });
  });

  it('recognizes ADMINISTRATOR, CREATOR, ADVISOR, and STANDARD roles only', () => {
    expect(isOrganizationMemberManagerRole('ADMINISTRATOR')).toBeTrue();
    expect(isOrganizationMemberManagerRole('ROLE_ADMINISTRATOR')).toBeTrue();
    expect(isOrganizationMemberManagerRole('STANDARD')).toBeTrue();
    expect(isOrganizationMemberManagerRole('CREATOR')).toBeTrue();
    expect(isOrganizationMemberManagerRole('ADVISOR')).toBeTrue();

    expect(isOrganizationMemberManagerRole('SALES')).toBeFalse();
    expect(isOrganizationMemberManagerRole('PURCHASES')).toBeFalse();
    expect(isOrganizationMemberManagerRole('VIEWER')).toBeFalse();
    expect(isOrganizationMemberManagerRole('READ_ONLY')).toBeFalse();
    expect(isOrganizationMemberManagerRole(null)).toBeFalse();
  });

  it('allows ADMINISTRATOR members', async () => {
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of(makeUserResponse('ADMINISTRATOR') as any)
    );

    const result = await firstValueFrom(
      TestBed.runInInjectionContext(() =>
        organizationMembersGuard(mockRoute, mockState)
      ) as Observable<boolean | UrlTree>
    );

    expect(result).toBeTrue();
  });

  it('allows STANDARD members', async () => {
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of(makeUserResponse('STANDARD') as any)
    );

    const result = await firstValueFrom(
      TestBed.runInInjectionContext(() =>
        organizationMembersGuard(mockRoute, mockState)
      ) as Observable<boolean | UrlTree>
    );

    expect(result).toBeTrue();
  });

  it('redirects non-Administrator and non-Standard members to /main/organization', async () => {
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of(makeUserResponse('VIEWER') as any)
    );

    const result = await firstValueFrom(
      TestBed.runInInjectionContext(() =>
        organizationMembersGuard(mockRoute, mockState)
      ) as Observable<boolean | UrlTree>
    );

    expect(result).toBe(fallbackTree);
    expect(routerSpy.createUrlTree).toHaveBeenCalledWith(['/main/organization']);
  });

  it('redirects when access_token is missing', () => {
    localStorageSpy.getItem.and.returnValue(null);

    const result = TestBed.runInInjectionContext(() =>
      organizationMembersGuard(mockRoute, mockState)
    );

    expect(result).toBe(fallbackTree);
    expect(routerSpy.createUrlTree).toHaveBeenCalledWith(['/main/organization']);
  });

  it('redirects on API error', async () => {
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      throwError(() => new Error('Network error'))
    );

    const result = await firstValueFrom(
      TestBed.runInInjectionContext(() =>
        organizationMembersGuard(mockRoute, mockState)
      ) as Observable<boolean | UrlTree>
    );

    expect(result).toBe(fallbackTree);
    expect(routerSpy.createUrlTree).toHaveBeenCalledWith(['/main/organization']);
  });
});
