import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { AccountSettings } from './account-settings';
import { AccountService } from '../../../../shared/services/account-service';

describe('AccountSettings', () => {
  let component: AccountSettings;
  let fixture: ComponentFixture<AccountSettings>;
  let accountServiceSpy: jasmine.SpyObj<AccountService>;

  beforeEach(async () => {
    accountServiceSpy = jasmine.createSpyObj('AccountService', [
      'getAllAccounts',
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
            code: '599',
            accountName: 'Legacy Expense',
            accountType: 'Expense',
            category: 'EXPENSE',
            entryType: 'DEBIT',
            status: 'ARCHIVED',
            description: 'Old expense account.',
            taxType: 'NONE',
          },
        ],
      } as any)
    );

    await TestBed.configureTestingModule({
      imports: [AccountSettings],
      providers: [
        provideRouter([]),
        { provide: AccountService, useValue: accountServiceSpy },
        MessageService,
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AccountSettings);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create and load only archived accounts', () => {
    expect(component).toBeTruthy();
    expect(component.archivedAccounts.length).toBe(1);
    expect(component.archivedAccounts[0].code).toBe('599');
  });

  it('should restore an archived account and remove it from the list', () => {
    accountServiceSpy.updateAccountStatus.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 'OK',
        data: { ...component.archivedAccounts[0], status: 'ACTIVE' },
      } as any)
    );

    component.restoreAccount(component.archivedAccounts[0]);
    expect(accountServiceSpy.updateAccountStatus).toHaveBeenCalledWith('acc-2', 'ACTIVE');
    expect(component.archivedAccounts.length).toBe(0);
  });
});
