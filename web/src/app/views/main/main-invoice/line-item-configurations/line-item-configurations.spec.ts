import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';

import { LineItemConfigurations } from './line-item-configurations';
import { LineItemService } from '../../../../shared/services/line-item-service';
import { AccountService } from '../../../../shared/services/account-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { UserService } from '../../../../shared/services/user-service';

describe('LineItemConfigurations', () => {
  let component: LineItemConfigurations;
  let fixture: ComponentFixture<LineItemConfigurations>;
  let lineItemServiceSpy: jasmine.SpyObj<LineItemService>;
  let accountServiceSpy: jasmine.SpyObj<AccountService>;
  let organizationServiceSpy: jasmine.SpyObj<OrganizationService>;
  let userServiceSpy: jasmine.SpyObj<UserService>;

  const sampleItems = [
    {
      id: 'li-1',
      itemCode: 'WEB-01',
      name: 'Web Development',
      description: 'Frontend and backend engineering',
      quantity: 1,
      unitAmount: 120,
      accountCode: '400',
      accountName: 'Sales Revenue',
    },
    {
      id: 'li-2',
      itemCode: null,
      name: 'Consulting',
      description: 'Architecture advisory session',
      quantity: 2,
      unitAmount: 150,
      accountCode: '410',
      accountName: 'Service Income',
    },
  ];

  function setupRole(role: string): void {
    organizationServiceSpy.getCurrentOrganization.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 200,
        data: { organizationId: 'org-1' },
      } as any)
    );
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 200,
        data: {
          organizationAffiliation: {
            count: 1,
            organizations: [{ organizationId: 'org-1', organizationName: 'Merra', role }],
          },
        },
      } as any)
    );
  }

  beforeEach(async () => {
    lineItemServiceSpy = jasmine.createSpyObj('LineItemService', [
      'getAll',
      'create',
      'update',
      'delete',
    ]);
    accountServiceSpy = jasmine.createSpyObj('AccountService', ['getAllAccounts']);
    organizationServiceSpy = jasmine.createSpyObj('OrganizationService', [
      'getCurrentOrganization',
    ]);
    userServiceSpy = jasmine.createSpyObj('UserService', ['getAuthenticatedUserDetails']);

    lineItemServiceSpy.getAll.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 200,
        data: sampleItems,
      } as any)
    );
    accountServiceSpy.getAllAccounts.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 200,
        data: [
          { code: '400', accountName: 'Sales Revenue', status: 'ACTIVE' },
          { code: '410', accountName: 'Service Income', status: 'ACTIVE' },
        ],
      } as any)
    );
    setupRole('STANDARD');

    await TestBed.configureTestingModule({
      imports: [LineItemConfigurations],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        MessageService,
        { provide: LineItemService, useValue: lineItemServiceSpy },
        { provide: AccountService, useValue: accountServiceSpy },
        { provide: OrganizationService, useValue: organizationServiceSpy },
        { provide: UserService, useValue: userServiceSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(LineItemConfigurations);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create and load predefined line items', () => {
    expect(component).toBeTruthy();
    expect(component.lineItems.length).toBe(2);
    expect(component.canManageLineItems).toBeTrue();
  });

  it('should allow ADMINISTRATOR and STANDARD to manage but deny SALES and VIEWER', () => {
    expect(component.isAllowedManageRole('ADMINISTRATOR')).toBeTrue();
    expect(component.isAllowedManageRole('ROLE_STANDARD')).toBeTrue();
    expect(component.isAllowedManageRole('SALES')).toBeFalse();
    expect(component.isAllowedManageRole('PURCHASES')).toBeFalse();
    expect(component.isAllowedManageRole('SALES_AND_PURCHASES')).toBeFalse();
    expect(component.isAllowedManageRole('VIEWER')).toBeFalse();
  });

  it('should disable manage actions when current user role is SALES', () => {
    setupRole('SALES');
    component.resolvePermissions();
    expect(component.canManageLineItems).toBeFalse();

    component.openCreateDialog();
    expect(component.showFormDialog).toBeFalse();
  });

  it('should filter items by name, code, description, or account', () => {
    component.searchQuery = 'web-01';
    expect(component.filteredItems.length).toBe(1);
    expect(component.filteredItems[0].name).toBe('Web Development');

    component.searchQuery = 'Service Income';
    expect(component.filteredItems.length).toBe(1);
    expect(component.filteredItems[0].name).toBe('Consulting');
  });

  it('should create a new predefined line item and add it to the list', () => {
    lineItemServiceSpy.create.and.returnValue(
      of({
        success: true,
        message: 'Created',
        response: 201,
        data: {
          id: 'li-3',
          itemCode: 'AUD-01',
          name: 'Audit Package',
          description: 'Annual financial audit',
          quantity: 1,
          unitAmount: 500,
          accountCode: '400',
          accountName: 'Sales Revenue',
        },
      } as any)
    );

    component.openCreateDialog();
    component.lineItemForm.patchValue({
      name: 'Audit Package',
      itemCode: 'AUD-01',
      description: 'Annual financial audit',
      quantity: 1,
      unitAmount: 500,
      accountCode: '400',
    });

    component.saveLineItem();

    expect(lineItemServiceSpy.create).toHaveBeenCalledWith({
      name: 'Audit Package',
      itemCode: 'AUD-01',
      description: 'Annual financial audit',
      quantity: 1,
      unitAmount: 500,
      accountCode: '400',
    });
    expect(component.lineItems.length).toBe(3);
    expect(component.showFormDialog).toBeFalse();
  });

  it('should delete a predefined line item after confirmation', () => {
    lineItemServiceSpy.delete.and.returnValue(
      of({
        success: true,
        message: 'Deleted',
        response: 200,
      } as any)
    );

    component.confirmDelete(component.lineItems[0]);
    expect(component.showDeleteDialog).toBeTrue();

    component.executeDelete();

    expect(lineItemServiceSpy.delete).toHaveBeenCalledWith('li-1');
    expect(component.lineItems.some((i) => i.id === 'li-1')).toBeFalse();
    expect(component.showDeleteDialog).toBeFalse();
  });
});
