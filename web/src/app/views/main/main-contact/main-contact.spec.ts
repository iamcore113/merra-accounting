import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';

import { MainContact } from './main-contact';
import { ContactService } from '../../../shared/services/contact-service';

describe('MainContact', () => {
  let component: MainContact;
  let fixture: ComponentFixture<MainContact>;
  let mockContactService: jasmine.SpyObj<ContactService>;

  beforeEach(async () => {
    mockContactService = jasmine.createSpyObj('ContactService', ['getContactsPaged']);
    mockContactService.getContactsPaged.and.returnValue(
      of({
        success: true,
        message: 'Success',
        response: 200,
        data: {
          items: [
            {
              contactId: 'c-1',
              contactName: 'Acme Corp',
              accountNumber: 'ACC-001',
              emailAddress: 'acme@example.com',
              isSupplier: true,
              isCustomer: false,
              status: 'ACTIVE',
            },
          ],
          totalElements: 25,
          totalPages: 3,
          page: 0,
          size: 10,
        },
      })
    );

    await TestBed.configureTestingModule({
      imports: [MainContact],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        MessageService,
        { provide: ContactService, useValue: mockContactService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MainContact);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should load the first 10 contacts via ContactService on init', () => {
    expect(mockContactService.getContactsPaged).toHaveBeenCalledWith(0, 10, '');
    expect(component.isLoading).toBeFalse();
    expect(component.contacts.length).toBe(1);
    expect(component.totalRecords).toBe(25);
    expect(component.pageSize).toBe(10);
    expect(component.contacts[0].name).toBe('Acme Corp');
  });

  it('should display skeleton rows when isLoading is true', () => {
    component.isLoading = true;
    expect(component.tableData.length).toBe(5);
    expect(component.tableData[0].id).toBe('skeleton-0');
  });

  it('should request next page when onLazyLoad fires', () => {
    mockContactService.getContactsPaged.calls.reset();
    component.onLazyLoad({ first: 10, rows: 10 });
    expect(mockContactService.getContactsPaged).toHaveBeenCalledWith(1, 10, '');
  });

  it('should open right sidebar drawer instead of navigating when goToNewContact is called', () => {
    expect(component.showNewContactDrawer).toBeFalse();
    component.goToNewContact();
    expect(component.showNewContactDrawer).toBeTrue();
  });

  it('should close drawer and reload contacts when onContactCreated is called', () => {
    component.showNewContactDrawer = true;
    mockContactService.getContactsPaged.calls.reset();

    component.onContactCreated();

    expect(component.showNewContactDrawer).toBeFalse();
    expect(mockContactService.getContactsPaged).toHaveBeenCalledWith(0, 10, '');
  });

  it('should close drawer when closeNewContactDrawer is called', () => {
    component.showNewContactDrawer = true;
    component.closeNewContactDrawer();
    expect(component.showNewContactDrawer).toBeFalse();
  });
});
