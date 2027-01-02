import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { MainAccounts } from './main-accounts';
import { AccountService } from '../../../shared/services/account-service';

describe('MainAccounts', () => {
  let component: MainAccounts;
  let fixture: ComponentFixture<MainAccounts>;
  let accountServiceSpy: jasmine.SpyObj<AccountService>;

  beforeEach(async () => {
    accountServiceSpy = jasmine.createSpyObj('AccountService', [
      'getAllAccounts',
      'getAccountMetadata',
      'checkCodeExists',
      'createAccount',
      'updateAccount',
      'updateAccountStatus',
    ]);

    accountServiceSpy.getAllAccounts.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 'OK',
        data: [
          {
            organizationID: 'org-1',
            accountID: 'acc-1',
            code: '100',
            accountName: 'Accounts Receivable',
            accountType: 'Current Asset',
            category: 'ASSET',
            entryType: 'DEBIT',
            status: 'ACTIVE',
            description: 'Money owed to the business.',
            taxType: 'NONE',
          },
          {
            organizationID: 'org-1',
            accountID: 'acc-2',
            code: '400',
            accountName: 'Sales Revenue',
            accountType: 'Revenue',
            category: 'REVENUE',
            entryType: 'CREDIT',
            status: 'ACTIVE',
            description: 'Income from core operations.',
            taxType: 'OUTPUT',
          },
        ],
      } as any)
    );

    accountServiceSpy.getAccountMetadata.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 'OK',
        data: {
          categories: [{ id: '1', name: 'ASSET', entryType: 'DEBIT' }],
          accountTypes: [{ id: '2', name: 'Current Asset', category: 'ASSET' }],
        },
      } as any)
    );

    await TestBed.configureTestingModule({
      imports: [MainAccounts],
      providers: [
        provideRouter([]),
        { provide: AccountService, useValue: accountServiceSpy },
        MessageService,
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MainAccounts);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create and load accounts', () => {
    expect(component).toBeTruthy();
    expect(component.accounts.length).toBe(2);
    expect(component.getCountByCategory('ASSET')).toBe(1);
    expect(component.getCountByCategory('REVENUE')).toBe(1);
  });

  it('should filter accounts by category and search query', () => {
    component.setCategory('REVENUE');
    expect(component.filteredAccounts.length).toBe(1);
    expect(component.filteredAccounts[0].code).toBe('400');

    component.setCategory('ALL');
    component.searchQuery = 'Receivable';
    expect(component.filteredAccounts.length).toBe(1);
    expect(component.filteredAccounts[0].code).toBe('100');
  });

  it('should default pagination to 10 rows and reset to first page on filter changes', () => {
    expect(component.pageSize).toBe(10);
    expect(component.first).toBe(0);

    component.onPageChange({ first: 10, rows: 25 });
    expect(component.first).toBe(10);
    expect(component.pageSize).toBe(25);

    component.setCategory('ASSET');
    expect(component.first).toBe(0);

    component.onPageChange({ first: 10, rows: 10 });
    component.setStatusFilter('ARCHIVED');
    expect(component.first).toBe(0);

    component.onPageChange({ first: 10, rows: 10 });
    component.onSearchChange();
    expect(component.first).toBe(0);
  });

  it('should open archive confirmation drawer for active accounts and archive on confirm', () => {
    const activeAccount = component.accounts[0];
    accountServiceSpy.updateAccountStatus.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 'OK',
        data: { ...activeAccount, status: 'ARCHIVED' },
      } as any)
    );

    component.onArchiveActionClick(activeAccount);
    expect(component.showArchiveDrawer).toBeTrue();
    expect(component.accountToArchive).toBe(activeAccount);
    expect(accountServiceSpy.updateAccountStatus).not.toHaveBeenCalled();

    component.confirmArchiveAccount();
    expect(accountServiceSpy.updateAccountStatus).toHaveBeenCalledWith('acc-1', 'ARCHIVED');
    expect(component.showArchiveDrawer).toBeFalse();
    expect(component.accountToArchive).toBeNull();
    expect(activeAccount.status).toBe('ARCHIVED');
  });
});
