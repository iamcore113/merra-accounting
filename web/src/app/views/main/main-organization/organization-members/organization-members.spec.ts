import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';

import { OrganizationMembers } from './organization-members';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { UserService } from '../../../../shared/services/user-service';

describe('OrganizationMembers', () => {
  let component: OrganizationMembers;
  let fixture: ComponentFixture<OrganizationMembers>;
  let organizationServiceSpy: jasmine.SpyObj<OrganizationService>;
  let userServiceSpy: jasmine.SpyObj<UserService>;

  const mockOrgResponse = {
    message: 'Success',
    success: true,
    response: 200,
    data: {
      organizationId: 'org-test-uuid',
      names: { displayName: 'Merra Core', legalName: 'Merra Core Inc.', description: '' },
    },
  };

  const makeUserResponse = (role: string) => ({
    message: 'Success',
    success: true,
    response: 200,
    data: {
      id: 'user-1',
      firstName: 'Alice',
      lastName: 'Owner',
      fullName: 'Alice Owner',
      email: 'alice@merra.com',
      organizationAffiliation: {
        count: 1,
        organizations: [
          { organizationId: 'org-test-uuid', organizationName: 'Merra Core', role },
        ],
      },
    },
  });

  const mockMembers = [
    {
      id: 'mem-1',
      userId: 'user-1',
      fullName: 'Alice Owner',
      email: 'alice@merra.com',
      role: 'ADMINISTRATOR',
      status: 'ACTIVE',
      isCreator: true,
    },
    {
      id: 'mem-2',
      userId: 'user-2',
      fullName: 'Bob Sales',
      email: 'bob@merra.com',
      role: 'SALES',
      status: 'ACTIVE',
      isCreator: false,
    },
    {
      id: 'mem-3',
      userId: null,
      fullName: null,
      email: 'pending@merra.com',
      role: 'VIEWER',
      status: 'PENDING',
      isCreator: false,
    },
  ];

  beforeEach(async () => {
    organizationServiceSpy = jasmine.createSpyObj('OrganizationService', [
      'getCurrentOrganization',
      'getOrganizationMembers',
      'updateOrganizationMemberRole',
      'removeOrganizationMember',
    ]);
    userServiceSpy = jasmine.createSpyObj('UserService', ['getAuthenticatedUserDetails']);

    organizationServiceSpy.getCurrentOrganization.and.returnValue(of(mockOrgResponse as any));
    organizationServiceSpy.getOrganizationMembers.and.returnValue(
      of({ message: 'Success', success: true, response: 200, data: mockMembers } as any)
    );
    organizationServiceSpy.updateOrganizationMemberRole.and.callFake((memberId: string, role: string) =>
      of({
        message: 'Updated',
        success: true,
        response: 200,
        data: { ...mockMembers[1], id: memberId, role },
      } as any)
    );
    organizationServiceSpy.removeOrganizationMember.and.returnValue(
      of({ message: 'Removed', success: true, response: 200, data: null } as any)
    );
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of(makeUserResponse('ADMINISTRATOR') as any)
    );

    await TestBed.configureTestingModule({
      imports: [OrganizationMembers],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        MessageService,
        { provide: OrganizationService, useValue: organizationServiceSpy },
        { provide: UserService, useValue: userServiceSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OrganizationMembers);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create and load organization members for ADMINISTRATOR', () => {
    expect(component).toBeTruthy();
    expect(component.canManageMembers).toBeTrue();
    expect(component.organizationMembers.length).toBe(3);

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.textContent).toContain('Manage Organization Members');
    expect(compiled.textContent).toContain('Alice Owner');
    expect(compiled.textContent).toContain('Bob Sales');
    expect(compiled.textContent).toContain('pending@merra.com');
  });

  it('should allow STANDARD members to access and manage members', () => {
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of(makeUserResponse('STANDARD') as any)
    );

    component.verifyAccessAndLoad();
    fixture.detectChanges();

    expect(component.canManageMembers).toBeTrue();
    expect(component.organizationMembers.length).toBe(3);
  });

  it('should redirect non-Administrator and non-Standard roles to /main/organization', () => {
    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigate');
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of(makeUserResponse('VIEWER') as any)
    );

    component.verifyAccessAndLoad();
    fixture.detectChanges();

    expect(component.canManageMembers).toBeFalse();
    expect(navigateSpy).toHaveBeenCalledWith(['/main/organization']);
  });

  it('should prevent creator role change, update non-creator role, and remove member via drawer', () => {
    const owner = component.organizationMembers[0];
    component.onMemberRoleChange(owner, 'VIEWER');
    expect(organizationServiceSpy.updateOrganizationMemberRole).not.toHaveBeenCalled();

    const bob = component.organizationMembers[1];
    component.onMemberRoleChange(bob, 'PURCHASES');
    expect(organizationServiceSpy.updateOrganizationMemberRole).toHaveBeenCalledWith('mem-2', 'PURCHASES');
    expect(component.organizationMembers[1].role).toBe('PURCHASES');

    component.confirmRemoveOrganizationMember(bob);
    expect(component.showRemoveMemberDrawer).toBeTrue();
    expect(component.memberToRemove?.id).toBe('mem-2');

    component.executeRemoveOrganizationMember();
    expect(organizationServiceSpy.removeOrganizationMember).toHaveBeenCalledWith('mem-2');
    expect(component.showRemoveMemberDrawer).toBeFalse();
    expect(component.memberToRemove).toBeNull();
    expect(component.organizationMembers.length).toBe(2);
  });

  it('should filter members by status and search query', () => {
    component.setStatusFilter('PENDING');
    expect(component.filteredOrganizationMembers.length).toBe(1);
    expect(component.filteredOrganizationMembers[0].email).toBe('pending@merra.com');

    component.setStatusFilter('ACTIVE');
    expect(component.filteredOrganizationMembers.length).toBe(2);

    component.memberSearch = 'bob';
    expect(component.filteredOrganizationMembers.length).toBe(1);
    expect(component.filteredOrganizationMembers[0].id).toBe('mem-2');
  });
});
