import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { ImportInvoices } from './import-invoices';
import { InvoiceService } from '../../../../shared/services/invoice-service';
import { ContactService } from '../../../../shared/services/contact-service';

describe('ImportInvoices', () => {
  let component: ImportInvoices;
  let fixture: ComponentFixture<ImportInvoices>;

  beforeEach(async () => {
    const invoiceServiceSpy = jasmine.createSpyObj('InvoiceService', [
      'parseInvoiceImportFile',
      'previewInvoiceImport',
      'commitInvoiceImport',
      'downloadInvoiceImportTemplate',
    ]);
    invoiceServiceSpy.downloadInvoiceImportTemplate.and.returnValue(of(new Blob()));

    const contactServiceSpy = jasmine.createSpyObj('ContactService', [
      'getAllContacts',
      'createContact',
    ]);
    contactServiceSpy.getAllContacts.and.returnValue(of({ success: true, data: [] }));

    await TestBed.configureTestingModule({
      imports: [ImportInvoices],
      providers: [
        provideRouter([]),
        MessageService,
        { provide: InvoiceService, useValue: invoiceServiceSpy },
        { provide: ContactService, useValue: contactServiceSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ImportInvoices);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
