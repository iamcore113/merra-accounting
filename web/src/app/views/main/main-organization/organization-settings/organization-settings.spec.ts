import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { DialogService } from 'primeng/dynamicdialog';

import { OrganizationSettings } from './organization-settings';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { PaymentTermTypes } from '../../../../shared/models/organization';
import { NetworkKeyService } from '../../../../shared/services/network-key-service';
import { InvitationService } from '../../../../shared/services/invitation-service';
import { InvoiceReminderService } from '../../../../shared/services/invoice-reminder-service';
import { UserService } from '../../../../shared/services/user-service';
import { UtilityService } from '../../../../shared/services/utility-service';

describe('OrganizationSettings', () => {
  let component: OrganizationSettings;
  let fixture: ComponentFixture<OrganizationSettings>;
  let organizationServiceSpy: jasmine.SpyObj<OrganizationService>;
  let networkKeyServiceSpy: jasmine.SpyObj<NetworkKeyService>;
  let invitationServiceSpy: jasmine.SpyObj<InvitationService>;
  let invoiceReminderServiceSpy: jasmine.SpyObj<InvoiceReminderService>;
  let userServiceSpy: jasmine.SpyObj<UserService>;
  let utilityServiceSpy: jasmine.SpyObj<UtilityService>;

  const mockOrgResponse = {
    message: 'Success',
    success: true,
    response: 200,
    data: {
      organizationId: 'org-test-uuid-settings',
      organizationType: { typeId: 'type-1', name: 'COMPANY' },
      names: { displayName: 'Merra Core', legalName: 'Merra Core Inc.', description: 'Financial technology.' },
      address: {
        email: 'billing@merra.com',
        country: 'US',
        currency: 'USD',
        timeZone: 'UTC',
        addresses: [
          {
            type: 'STREET',
            addresses: ['500 Market St'],
            city: 'San Francisco',
            country: 'US',
            postalCode: '94105'
          }
        ]
      },
      website: 'https://merra.com',
      createdDate: '2026-01-01',
      status: 'ACTIVE_ACCOUNT',
      financialYear: { yearEndDay: '31', yearEndMonth: '12' },
      externalLinks: [
        { linkType: 'FACEBOOK', url: 'https://facebook.com/merra' }
      ]
    }
  };

  beforeEach(async () => {
    organizationServiceSpy = jasmine.createSpyObj('OrganizationService', [
      'getCurrentOrganization',
      'getOrganizationMetadata',
      'updateCurrentOrganization',
      'getPaymentTerms',
      'updatePaymentTerms',
      'getOrganizationMembers',
      'updateOrganizationMemberRole',
      'removeOrganizationMember'
    ]);
    organizationServiceSpy.getCurrentOrganization.and.returnValue(of(mockOrgResponse));
    organizationServiceSpy.getOrganizationMembers.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: [
        {
          id: 'mem-owner',
          userId: 'user-owner',
          fullName: 'Alice Owner',
          email: 'alice@merra.com',
          role: 'ADMINISTRATOR',
          status: 'ACTIVE',
          isCreator: true,
          isInvited: false
        },
        {
          id: 'mem-2',
          userId: 'user-2',
          fullName: 'Bob Sales',
          email: 'bob@merra.com',
          role: 'SALES',
          status: 'ACTIVE',
          isCreator: false,
          isInvited: true
        }
      ]
    }));
    organizationServiceSpy.updateOrganizationMemberRole.and.returnValue(of({
      message: 'Role updated',
      success: true,
      response: 200,
      data: {
        id: 'mem-2',
        userId: 'user-2',
        fullName: 'Bob Sales',
        email: 'bob@merra.com',
        role: 'PURCHASES',
        status: 'ACTIVE',
        isCreator: false,
        isInvited: true
      }
    }));
    organizationServiceSpy.removeOrganizationMember.and.returnValue(of({
      message: 'Removed',
      success: true,
      response: 200,
      data: null
    }));
    organizationServiceSpy.updatePaymentTerms.and.returnValue(of({
      message: 'Payment terms updated',
      success: true,
      response: 200,
      data: {
        bills: { day: 5, type: PaymentTermTypes.OFCURRENTMONTH },
        sales: { day: 20, type: PaymentTermTypes.OFFOLLOWINGMONTH }
      }
    }));
    organizationServiceSpy.getOrganizationMetadata.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: {
        organizationTypes: [{ id: 'type-1', name: 'Company' }],
        organizationAddressTypes: [{ id: 'addr-type-1', name: 'Street Address' }],
        addresses: [],
        paymentTerms: { subElements: [], types: [] }
      }
    }));

    networkKeyServiceSpy = jasmine.createSpyObj('NetworkKeyService', [
      'getActiveKeys',
      'generateNetworkKey',
      'deleteNetworkKey'
    ]);
    networkKeyServiceSpy.getActiveKeys.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: []
    }));

    invitationServiceSpy = jasmine.createSpyObj('InvitationService', [
      'getInvitations',
      'createInvitation',
      'revokeInvitation'
    ]);
    invitationServiceSpy.getInvitations.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: []
    }));

    utilityServiceSpy = jasmine.createSpyObj('UtilityService', ['getCountries']);
    utilityServiceSpy.getCountries.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: [{ countryName: 'United States', isoAlpha2Code: 'US', code: 'USD' }]
    }));

    userServiceSpy = jasmine.createSpyObj('UserService', ['getAuthenticatedUserDetails']);
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: {
        id: 'user-1',
        firstName: 'Alex',
        lastName: 'Standard',
        fullName: 'Alex Standard',
        gender: 'male',
        country: 'US',
        email: 'alex@merra.com',
        organizationAffiliation: {
          count: 1,
          organizations: [
            { organizationId: 'org-test-uuid-settings', organizationName: 'Merra Core', role: 'STANDARD' }
          ]
        }
      }
    }));

    invoiceReminderServiceSpy = jasmine.createSpyObj('InvoiceReminderService', [
      'getSettings',
      'updateSettings',
      'getCustomerContacts',
      'setContactExclusion',
      'bulkSetContactExclusions'
    ]);
    invoiceReminderServiceSpy.getSettings.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: {
        organizationId: 'org-test-uuid-settings',
        enabled: true,
        daysBeforeDue: 3,
        excludedCustomerCount: 0,
        totalCustomerCount: 1
      }
    }));
    invoiceReminderServiceSpy.getCustomerContacts.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: [
        {
          contactId: 'cust-1',
          name: 'Acme Buyer',
          emailAddress: 'buyer@acme.com',
          accountNumber: 'CUST-1001',
          contactStatus: 'ACTIVE',
          isTenant: false,
          excludeFromInvoiceReminders: false
        }
      ]
    }));

    await TestBed.configureTestingModule({
      imports: [OrganizationSettings],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        MessageService,
        DialogService,
        { provide: OrganizationService, useValue: organizationServiceSpy },
        { provide: NetworkKeyService, useValue: networkKeyServiceSpy },
        { provide: InvitationService, useValue: invitationServiceSpy },
        { provide: InvoiceReminderService, useValue: invoiceReminderServiceSpy },
        { provide: UserService, useValue: userServiceSpy },
        { provide: UtilityService, useValue: utilityServiceSpy }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(OrganizationSettings);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should initialize and load default category (details)', () => {
    expect(component).toBeTruthy();
    expect(component.activeCategory()).toBe('details');
    expect(component.organizationForm.get('names.displayName')?.value).toBe('Merra Core');
    expect(component.addresses.length).toBe(1);
  });

  it('should switch categories correctly', () => {
    component.selectCategory('finances');
    expect(component.activeCategory()).toBe('finances');

    component.selectCategory('connected-sites');
    expect(component.activeCategory()).toBe('connected-sites');

    component.selectCategory('network-keys');
    expect(component.activeCategory()).toBe('network-keys');

    component.selectCategory('invoice-reminders');
    expect(component.activeCategory()).toBe('invoice-reminders');
  });

  it('should allow STANDARD members to view and update invoice reminders and contact exclusions', () => {
    expect(component.canManageInvoiceReminders).toBeTrue();
    expect(component.invoiceRemindersEnabled).toBeTrue();
    expect(component.invoiceReminderDaysBefore).toBe(3);
    expect(component.reminderCustomerContacts.length).toBe(1);

    invoiceReminderServiceSpy.updateSettings.and.returnValue(of({
      message: 'Updated',
      success: true,
      response: 200,
      data: {
        organizationId: 'org-test-uuid-settings',
        enabled: false,
        daysBeforeDue: 5,
        excludedCustomerCount: 0,
        totalCustomerCount: 1
      }
    }));

    component.invoiceRemindersEnabled = false;
    component.invoiceReminderDaysBefore = 5;
    component.saveInvoiceReminderSettings();

    expect(invoiceReminderServiceSpy.updateSettings).toHaveBeenCalledWith({
      enabled: false,
      daysBeforeDue: 5
    });
    expect(component.invoiceRemindersEnabled).toBeFalse();
    expect(component.invoiceReminderDaysBefore).toBe(5);
  });

  it('should show confirmation dialog explaining consequences when toggling off invoice reminders', async () => {
    const dialogService = TestBed.inject(DialogService);
    const closeSubject = new (await import('rxjs')).Subject<boolean>();
    const openSpy = spyOn(dialogService, 'open').and.returnValue({
      onClose: closeSubject.asObservable(),
    } as any);

    // Cancel ("Keep Enabled") path: switch must stay true before and after closing
    component.onInvoiceRemindersToggleClick(new MouseEvent('click'));

    expect(openSpy).toHaveBeenCalled();
    const dialogConfig = openSpy.calls.mostRecent().args[1] as any;
    expect(dialogConfig?.data?.title).toBe('Turn Off Invoice Reminders?');
    expect(dialogConfig?.data?.messages?.join(' ')).toContain('stop all automated due-date reminder emails');
    expect(component.invoiceRemindersEnabled).toBeTrue();

    closeSubject.next(false);
    expect(component.invoiceRemindersEnabled).toBeTrue();
    expect(invoiceReminderServiceSpy.updateSettings).not.toHaveBeenCalled();

    // Confirm ("Turn Off Reminders") path: should disable reminders and persist via updateSettings
    invoiceReminderServiceSpy.updateSettings.and.returnValue(of({
      message: 'Updated',
      success: true,
      response: 200,
      data: {
        organizationId: 'org-test-uuid-settings',
        enabled: false,
        daysBeforeDue: 3,
        excludedCustomerCount: 0,
        totalCustomerCount: 1
      }
    }));

    const confirmSubject = new (await import('rxjs')).Subject<boolean>();
    openSpy.and.returnValue({ onClose: confirmSubject.asObservable() } as any);

    component.onInvoiceRemindersToggleClick(new MouseEvent('click'));
    expect(component.invoiceRemindersEnabled).toBeTrue();
    confirmSubject.next(true);

    expect(invoiceReminderServiceSpy.updateSettings).toHaveBeenCalledWith({
      enabled: false,
      daysBeforeDue: 3
    });
    expect(component.invoiceRemindersEnabled).toBeFalse();

    // Toggling back ON should persist immediately so it survives a browser refresh
    invoiceReminderServiceSpy.updateSettings.and.returnValue(of({
      message: 'Updated',
      success: true,
      response: 200,
      data: {
        organizationId: 'org-test-uuid-settings',
        enabled: true,
        daysBeforeDue: 3,
        excludedCustomerCount: 0,
        totalCustomerCount: 1
      }
    }));

    component.onInvoiceRemindersToggleClick(new MouseEvent('click'));
    expect(invoiceReminderServiceSpy.updateSettings).toHaveBeenCalledWith({
      enabled: true,
      daysBeforeDue: 3
    });
    expect(component.invoiceRemindersEnabled).toBeTrue();
  });

  it('should block non-Administrator and non-Standard members from toggling or updating invoice reminders', () => {
    const dialogService = TestBed.inject(DialogService);
    const openSpy = spyOn(dialogService, 'open');

    for (const restrictedRole of ['SALES', 'PURCHASES', 'SALES_AND_PURCHASES', 'DRAFT_SALES_AND_PURCHASES', 'VIEWER']) {
      userServiceSpy.getAuthenticatedUserDetails.and.returnValue(of({
        message: 'Success',
        success: true,
        response: 200,
        data: {
          id: 'user-restricted',
          firstName: 'Sam',
          lastName: 'Sales',
          fullName: 'Sam Sales',
          gender: 'male',
          country: 'US',
          email: 'sam@merra.com',
          organizationAffiliation: {
            count: 1,
            organizations: [
              { organizationId: 'org-test-uuid-settings', organizationName: 'Merra Core', role: restrictedRole }
            ]
          }
        }
      }));

      component.loadOrganization();
      expect(component.canManageInvoiceReminders).toBeFalse();

      component.onInvoiceRemindersToggleClick(new MouseEvent('click'));
      component.saveInvoiceReminderSettings();
      expect(openSpy).not.toHaveBeenCalled();
      expect(invoiceReminderServiceSpy.updateSettings).not.toHaveBeenCalled();
    }
  });

  it('should handle address dialog lifecycle', () => {
    component.openAddAddressDialog();
    expect(component.showAddressDialog).toBeTrue();
    expect(component.editingAddressIndex).toBeNull();

    component.closeAddressDialog();
    expect(component.showAddressDialog).toBeFalse();
  });

  it('should persist external links for the 4 supported platforms', () => {
    expect(component.externalLinkPlatforms.map((p) => p.value)).toEqual([
      'FACEBOOK',
      'X',
      'INSTAGRAM',
      'LINKEDIN'
    ]);
    expect(component.externalLinks.length).toBe(1);

    organizationServiceSpy.updateCurrentOrganization.and.returnValue(of({
      ...mockOrgResponse,
      data: {
        ...mockOrgResponse.data,
        externalLinks: [
          { linkType: 'FACEBOOK', url: 'https://facebook.com/merra' },
          { linkType: 'LINKEDIN', url: 'https://linkedin.com/company/merra' }
        ]
      }
    }));

    component.newLinkPlatform = 'LINKEDIN';
    component.newLinkUrl = 'https://linkedin.com/company/merra';
    component.addExternalLink();

    expect(organizationServiceSpy.updateCurrentOrganization).toHaveBeenCalled();
    expect(component.externalLinks.length).toBe(2);
  });

  it('should persist Bills and Sales default payment terms via OrganizationService', () => {
    component.onBillsTermTypeChange(PaymentTermTypes.OFCURRENTMONTH);
    component.billsTermDay = 5;
    component.onSalesTermTypeChange(PaymentTermTypes.OFFOLLOWINGMONTH);
    component.salesTermDay = 20;

    expect(component.isPaymentTermsValid).toBeTrue();
    expect(component.hasPaymentTermsChanged()).toBeTrue();

    component.updatePaymentTerms();

    expect(organizationServiceSpy.updatePaymentTerms).toHaveBeenCalledWith({
      bills: { day: 5, type: PaymentTermTypes.OFCURRENTMONTH },
      sales: { day: 20, type: PaymentTermTypes.OFFOLLOWINGMONTH }
    });
    expect(component.hasPaymentTermsChanged()).toBeFalse();
  });

  it('should render switch and create organization actions in settings header and navigate correctly', () => {
    const compiled = fixture.nativeElement as HTMLElement;
    const topNavActions = compiled.querySelector('.settings-top-bar .top-nav-actions');
    const buttons = topNavActions?.querySelectorAll('button');

    expect(buttons?.length).toBe(2);
    expect(topNavActions?.textContent).toContain('Switch');

    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigate');

    component.onSwitchOrganization();
    expect(navigateSpy).toHaveBeenCalledWith(['/select-organization']);

    component.onCreateAnotherOrganization();
    expect(navigateSpy).toHaveBeenCalledWith(['/create/organization', 'billing@merra.com']);
  });

  it('should allow Administrator and Standard users to manage, change role, and remove organization members in Manage details', async () => {
    expect(component.canManageMembers).toBeTrue();
    expect(component.organizationMembers.length).toBe(2);

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.textContent).toContain('Manage Organization Members');
    expect(compiled.textContent).toContain('Alice Owner');
    expect(compiled.textContent).toContain('Bob Sales');

    // Creator role cannot be changed
    const owner = component.organizationMembers[0];
    component.onMemberRoleChange(owner, 'VIEWER');
    expect(organizationServiceSpy.updateOrganizationMemberRole).not.toHaveBeenCalled();

    // Non-creator role can be updated
    const bob = component.organizationMembers[1];
    component.onMemberRoleChange(bob, 'PURCHASES');
    expect(organizationServiceSpy.updateOrganizationMemberRole).toHaveBeenCalledWith('mem-2', 'PURCHASES');
    expect(component.organizationMembers[1].role).toBe('PURCHASES');

    // Confirm removal via right-side drawer removes the member
    component.confirmRemoveOrganizationMember(bob);
    expect(component.showRemoveMemberDrawer).toBeTrue();
    expect(component.memberToRemove?.id).toBe('mem-2');

    component.executeRemoveOrganizationMember();

    expect(organizationServiceSpy.removeOrganizationMember).toHaveBeenCalledWith('mem-2');
    expect(component.showRemoveMemberDrawer).toBeFalse();
    expect(component.memberToRemove).toBeNull();
    expect(component.organizationMembers.length).toBe(1);
  });

  it('should hide member management for non-Administrator and non-Standard roles', () => {
    userServiceSpy.getAuthenticatedUserDetails.and.returnValue(of({
      message: 'Success',
      success: true,
      response: 200,
      data: {
        id: 'user-viewer',
        firstName: 'Vera',
        lastName: 'Viewer',
        fullName: 'Vera Viewer',
        gender: 'female',
        country: 'US',
        email: 'vera@merra.com',
        organizationAffiliation: {
          count: 1,
          organizations: [
            { organizationId: 'org-test-uuid-settings', organizationName: 'Merra Core', role: 'VIEWER' }
          ]
        }
      }
    }));

    component.loadOrganization();
    fixture.detectChanges();

    expect(component.canManageMembers).toBeFalse();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.textContent).not.toContain('Manage Organization Members');
  });
});
