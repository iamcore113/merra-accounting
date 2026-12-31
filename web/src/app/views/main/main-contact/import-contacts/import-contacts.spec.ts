import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { ImportContacts } from './import-contacts';
import { ContactService } from '../../../../shared/services/contact-service';

describe('ImportContacts', () => {
  let component: ImportContacts;
  let fixture: ComponentFixture<ImportContacts>;
  let contactServiceSpy: jasmine.SpyObj<ContactService>;

  beforeEach(async () => {
    contactServiceSpy = jasmine.createSpyObj('ContactService', [
      'parseContactImportFile',
      'previewContactImport',
      'commitContactImport',
      'downloadContactImportTemplate',
    ]);

    await TestBed.configureTestingModule({
      imports: [ImportContacts],
      providers: [
        provideRouter([]),
        MessageService,
        { provide: ContactService, useValue: contactServiceSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ImportContacts);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(component.activeStep).toBe(1);
  });

  it('should reject unsupported file extension', () => {
    const file = new File(['hello'], 'contacts.txt', { type: 'text/plain' });
    const event = { target: { files: [file], value: 'contacts.txt' } } as unknown as Event;

    component.onFileInputChange(event);

    expect(component.uploadError).toContain('Unsupported file type');
    expect(contactServiceSpy.parseContactImportFile).not.toHaveBeenCalled();
  });

  it('should build mapped row candidates and advance to preview step', () => {
    component.parseResult = {
      fileName: 'contacts.xlsx',
      fileType: 'XLSX',
      sheetNames: ['Contacts'],
      selectedSheet: 'Contacts',
      headerRowIndex: 1,
      columns: [
        { index: 0, header: 'Company Name', sampleValues: ['Acme Corp'] },
        { index: 1, header: 'Email', sampleValues: ['a@acme.com'] },
        { index: 2, header: 'CC Email', sampleValues: ['cc@acme.com'] },
        { index: 3, header: 'Contact Type', sampleValues: ['customer'] },
      ],
      targetFields: [
        { key: 'name', label: 'Contact / Business Name', required: true, maxLength: 255, description: '' },
        { key: 'emailAddress', label: 'Email Address', required: false, maxLength: 100, description: '' },
        { key: 'ccEmail', label: 'CC Email (Optional)', required: false, maxLength: 255, description: '' },
        { key: 'relationship', label: 'Contact Type', required: false, maxLength: 50, description: '' },
      ],
      suggestedMappings: { name: 0, emailAddress: 1, ccEmail: 2, relationship: 3 },
      rows: [{ 0: 'Acme Corp', 1: 'a@acme.com', 2: 'cc@acme.com', 3: 'customer' }],
      totalRows: 1,
      maxRows: 1000,
      truncated: false,
    };
    component.fieldMappings = { name: 0, emailAddress: 1, ccEmail: 2, relationship: 3 };

    contactServiceSpy.previewContactImport.and.returnValue(
      of({
        success: true,
        message: 'OK',
        response: 200,
        data: {
          rows: [
            {
              rowNumber: 2,
              name: 'Acme Corp',
              firstName: null,
              lastName: null,
              emailAddress: 'a@acme.com',
              ccEmail: 'cc@acme.com',
              accountNumber: null,
              isCustomer: true,
              isSupplier: false,
              relationshipLabel: 'Customer',
              taxNumber: null,
              companyNumber: null,
              contactStatus: 'ACTIVE',
              excludeFromInvoiceReminders: false,
              status: 'READY',
              duplicate: false,
              duplicateFields: [],
              errors: [],
              warnings: [],
              selectable: true,
            },
          ],
          totalRows: 1,
          readyCount: 1,
          warningCount: 0,
          duplicateCount: 0,
          errorCount: 0,
        },
      })
    );

    component.goToStep3Preview();

    expect(contactServiceSpy.previewContactImport).toHaveBeenCalled();
    expect(component.activeStep).toBe(3);
    expect(component.selectedCount).toBe(1);
    expect(component.candidates[0].ccEmail).toBe('cc@acme.com');
  });

  it('should select only valid rows and ignore duplicates/errors', () => {
    component.previewResult = {
      rows: [
        {
          rowNumber: 2, name: 'Good', firstName: null, lastName: null, emailAddress: null, ccEmail: null,
          accountNumber: null, isCustomer: true, isSupplier: false, relationshipLabel: 'Customer',
          taxNumber: null, companyNumber: null, contactStatus: 'ACTIVE', excludeFromInvoiceReminders: false,
          status: 'READY', duplicate: false, duplicateFields: [], errors: [], warnings: [], selectable: true,
        },
        {
          rowNumber: 3, name: 'Dup', firstName: null, lastName: null, emailAddress: null, ccEmail: null,
          accountNumber: null, isCustomer: true, isSupplier: false, relationshipLabel: 'Customer',
          taxNumber: null, companyNumber: null, contactStatus: 'ACTIVE', excludeFromInvoiceReminders: false,
          status: 'DUPLICATE', duplicate: true, duplicateFields: ['name'], errors: [], warnings: ['Already exists'], selectable: false,
        },
        {
          rowNumber: 4, name: null, firstName: null, lastName: null, emailAddress: 'bad', ccEmail: null,
          accountNumber: null, isCustomer: true, isSupplier: false, relationshipLabel: 'Customer',
          taxNumber: null, companyNumber: null, contactStatus: 'ACTIVE', excludeFromInvoiceReminders: false,
          status: 'ERROR', duplicate: false, duplicateFields: [], errors: ['Invalid email'], warnings: [], selectable: false,
        },
      ],
      totalRows: 3,
      readyCount: 1,
      warningCount: 0,
      duplicateCount: 1,
      errorCount: 1,
    };

    component.selectAllValid();

    expect(component.selectedCount).toBe(1);
    expect(component.isRowSelected(2)).toBeTrue();
    expect(component.isRowSelected(3)).toBeFalse();
    expect(component.isRowSelected(4)).toBeFalse();
  });
});
