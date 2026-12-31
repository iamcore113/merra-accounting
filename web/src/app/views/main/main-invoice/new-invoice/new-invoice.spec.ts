import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';

import { NewInvoice } from './new-invoice';
import { ContactService } from '../../../../shared/services/contact-service';
import { InvoiceService } from '../../../../shared/services/invoice-service';
import { LineItemService } from '../../../../shared/services/line-item-service';
import { OrganizationService } from '../../../../shared/services/organization-service';
import { PaymentTermTypes } from '../../../../shared/models/organization';

describe('NewInvoice', () => {
  let component: NewInvoice;
  let fixture: ComponentFixture<NewInvoice>;
  let mockContactService: jasmine.SpyObj<ContactService>;
  let mockInvoiceService: jasmine.SpyObj<InvoiceService>;
  let mockLineItemService: jasmine.SpyObj<LineItemService>;
  let mockOrganizationService: jasmine.SpyObj<OrganizationService>;

  beforeEach(async () => {
    mockContactService = jasmine.createSpyObj('ContactService', [
      'getAllContacts',
      'createContact',
      'checkAccountNumberExists'
    ]);
    mockInvoiceService = jasmine.createSpyObj('InvoiceService', [
      'getInvoiceMetadata',
      'checkInvoiceNumberExists',
      'createInvoice'
    ]);
    mockLineItemService = jasmine.createSpyObj('LineItemService', ['getAll']);
    mockOrganizationService = jasmine.createSpyObj('OrganizationService', ['getPaymentTerms']);
    mockOrganizationService.getPaymentTerms.and.returnValue(
      of({
        success: true,
        message: 'Success',
        response: 200,
        data: {
          bills: { day: 10, type: PaymentTermTypes.DAYSAFTERBILLDATE },
          sales: { day: 20, type: PaymentTermTypes.OFFOLLOWINGMONTH }
        }
      })
    );
    mockLineItemService.getAll.and.returnValue(
      of({
        success: true,
        message: 'Success',
        response: 200,
        data: [
          {
            id: 'cat-1',
            itemCode: 'WEB-01',
            name: 'Web Development',
            description: 'Custom web engineering',
            quantity: 2,
            unitAmount: 120,
            accountCode: '410',
            accountName: 'Service Income'
          }
        ]
      } as any)
    );

    mockContactService.getAllContacts.and.returnValue(
      of({
        success: true,
        message: 'Success',
        response: 200,
        data: [
          { contactId: 'c-cust', contactName: 'Customer Only', isCustomer: true, isSupplier: false },
          { contactId: 'c-supp', contactName: 'Supplier Only', isCustomer: false, isSupplier: true },
          { contactId: 'c-both', contactName: 'Both Client', isCustomer: true, isSupplier: true }
        ]
      })
    );

    mockContactService.createContact.and.returnValue(
      of({
        success: true,
        message: 'Contact created successfully',
        response: 200,
        data: { contactId: 'c-999', contactName: 'New Test Client' }
      })
    );

    mockContactService.checkAccountNumberExists.and.returnValue(
      of({
        success: true,
        message: 'Checked',
        response: 200,
        data: { accountNumber: 'CUST-1001', exists: false }
      })
    );

    mockInvoiceService.getInvoiceMetadata.and.returnValue(
      of({
        success: true,
        message: 'Success',
        response: 200,
        data: {
          invoiceTypes: [{ id: 'CUSTOMER_INVOICE', name: 'Customer Invoice' }],
          invoiceStatusCodes: [{ id: '1', code: 'DRAFT' }],
          lineAmountTypes: [{ id: '1', name: 'EXCLUSIVE' }]
        }
      })
    );

    await TestBed.configureTestingModule({
      imports: [NewInvoice],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        MessageService,
        { provide: ContactService, useValue: mockContactService },
        { provide: InvoiceService, useValue: mockInvoiceService },
        { provide: LineItemService, useValue: mockLineItemService },
        { provide: OrganizationService, useValue: mockOrganizationService }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(NewInvoice);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should open new contact dialog instead of navigating away', () => {
    const dummyEvent = new MouseEvent('click');
    spyOn(dummyEvent, 'stopPropagation');

    expect(component.showNewContactDialog).toBeFalse();
    component.openNewContactDialog(dummyEvent);

    expect(dummyEvent.stopPropagation).toHaveBeenCalled();
    expect(component.showNewContactDialog).toBeTrue();
    expect(component.newContactForm).toBeDefined();
    expect(component.newContactForm.get('name')?.value).toBe('');
    expect(component.newContactForm.get('isCustomer')?.value).toBeTrue();
    expect(component.newContactForm.get('isSupplier')?.value).toBeFalse();
  });

  it('should require at least one relationship type', () => {
    component.openNewContactDialog();
    component.newContactForm.patchValue({
      name: 'New Test Client',
      isCustomer: false,
      isSupplier: false
    });

    component.saveNewContact();

    expect(mockContactService.createContact).not.toHaveBeenCalled();
    expect(component.showNewContactDialog).toBeTrue();
  });

  it('should validate and create new contact and select it in the invoice form', () => {
    component.openNewContactDialog();
    component.newContactForm.patchValue({
      name: 'New Test Client',
      isCustomer: true,
      isSupplier: false
    });

    component.saveNewContact();

    expect(mockContactService.createContact).toHaveBeenCalledWith(
      jasmine.objectContaining({
        name: 'New Test Client',
        isCustomer: true,
        isSupplier: false,
        contactStatus: 'ACTIVE'
      })
    );

    expect(component.showNewContactDialog).toBeFalse();
    expect(component.invoiceForm.get('contact')?.value).toBe('c-999');
    expect(component.contacts.some(c => c.id === 'c-999')).toBeTrue();
  });

  it('should close dialog when canceled', () => {
    component.openNewContactDialog();
    expect(component.showNewContactDialog).toBeTrue();

    component.onCloseNewContactDialog();
    expect(component.showNewContactDialog).toBeFalse();
  });

  it('should map contact types, typeLabels, and typeInitials correctly', () => {
    expect(component.contacts.length).toBe(3);
    const cust = component.contacts.find(c => c.id === 'c-cust');
    const supp = component.contacts.find(c => c.id === 'c-supp');
    const both = component.contacts.find(c => c.id === 'c-both');

    expect(cust?.typeLabel).toBe('Customer');
    expect(cust?.typeInitials).toBe('CT');
    expect(cust?.displayName).toBe('Customer Only (CT)');

    expect(supp?.typeLabel).toBe('Supplier');
    expect(supp?.typeInitials).toBe('SP');
    expect(supp?.displayName).toBe('Supplier Only (SP)');

    expect(both?.typeLabel).toBe('Both');
    expect(both?.typeInitials).toBe('BT');
    expect(both?.displayName).toBe('Both Client (BT)');
  });

  it('should prevent creating a customer invoice when the selected contact is only a supplier', () => {
    component.types = [
      { code: 'CUSTOMER_INVOICE', name: 'Customer Invoice (Sales)' },
      { code: 'SUPPLIER_INVOICE', name: 'Supplier Invoice (Bills)' }
    ];

    // Select Customer Invoice type and Supplier only contact
    component.invoiceForm.patchValue({
      type: 'CUSTOMER_INVOICE',
      contact: 'c-supp'
    });

    expect(component.contactTypeMismatchError).toBeTruthy();
    expect(component.contactTypeMismatchError).toContain("only a Supplier, not a Customer");
    expect(component.invoiceForm.get('type')?.hasError('contactTypeMismatch')).toBeTrue();
  });

  it('should allow creating a customer invoice when contact is customer or both', () => {
    component.types = [
      { code: 'CUSTOMER_INVOICE', name: 'Customer Invoice (Sales)' },
      { code: 'SUPPLIER_INVOICE', name: 'Supplier Invoice (Bills)' }
    ];

    // Select Customer Invoice with Customer Only contact
    component.invoiceForm.patchValue({
      type: 'CUSTOMER_INVOICE',
      contact: 'c-cust'
    });
    expect(component.contactTypeMismatchError).toBeNull();

    // Select Customer Invoice with Both contact
    component.invoiceForm.patchValue({
      type: 'CUSTOMER_INVOICE',
      contact: 'c-both'
    });
    expect(component.contactTypeMismatchError).toBeNull();
  });

  it('should prevent creating a supplier invoice when the selected contact is only a customer', () => {
    component.types = [
      { code: 'CUSTOMER_INVOICE', name: 'Customer Invoice (Sales)' },
      { code: 'SUPPLIER_INVOICE', name: 'Supplier Invoice (Bills)' }
    ];

    component.invoiceForm.patchValue({
      type: 'SUPPLIER_INVOICE',
      contact: 'c-cust'
    });

    expect(component.contactTypeMismatchError).toBeTruthy();
    expect(component.contactTypeMismatchError).toContain("only a Customer, not a Supplier");
  });

  describe('Invoice Number Constraints', () => {
    beforeEach(() => {
      component.types = [
        { code: 'CUSTOMER_INVOICE', name: 'Customer Invoice (Sales)' },
        { code: 'SUPPLIER_INVOICE', name: 'Supplier Invoice (Bills)' }
      ];
    });

    it('should allow customer invoice with blank invoice number', () => {
      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE',
        invoiceNumber: ''
      });
      const invoiceNumberCtrl = component.invoiceForm.get('invoiceNumber');
      expect(invoiceNumberCtrl?.valid).toBeTrue();
      expect(component.isCurrentTypeCustomerInvoice).toBeTrue();
      expect(component.isCurrentTypeSupplierInvoice).toBeFalse();
    });

    it('should validate customer invoice number starts with INV- if provided', () => {
      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE',
        invoiceNumber: '12345'
      });
      const invoiceNumberCtrl = component.invoiceForm.get('invoiceNumber');
      expect(invoiceNumberCtrl?.hasError('invalidPrefix')).toBeTrue();

      invoiceNumberCtrl?.setValue('INV-0001');
      expect(invoiceNumberCtrl?.valid).toBeTrue();
    });

    it('should constrain customer invoice suffix to max 9 characters (13 total with INV-)', () => {
      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE'
      });
      const inputEl = document.createElement('input');
      inputEl.value = 'INV-2026-0001999';
      component.onCustomerInvoiceSuffixInput({ target: inputEl } as unknown as Event);

      expect(component.invoiceForm.get('customerInvoiceSuffix')?.value).toBe('2026-0001');
      expect(component.invoiceForm.get('invoiceNumber')?.value).toBe('INV-2026-0001');
      expect(component.invoiceForm.get('invoiceNumber')?.value.length).toBe(13);
    });

    it('should constrain supplier invoice number to max 13 characters', () => {
      component.invoiceForm.patchValue({
        type: 'SUPPLIER_INVOICE'
      });
      const inputEl = document.createElement('input');
      inputEl.value = 'BILL-2026-0010099';
      component.onSupplierInvoiceInput({ target: inputEl } as unknown as Event);

      expect(component.invoiceForm.get('invoiceNumber')?.value).toBe('BILL-2026-001');
      expect(component.invoiceForm.get('invoiceNumber')?.value.length).toBe(13);
      expect(component.invoiceForm.get('invoiceNumber')?.valid).toBeTrue();
    });

    it('should fail supplier invoice validation if length exceeds 13 characters', () => {
      component.invoiceForm.patchValue({
        type: 'SUPPLIER_INVOICE',
        invoiceNumber: '12345678901234'
      });
      expect(component.invoiceForm.get('invoiceNumber')?.hasError('maxlength')).toBeTrue();
    });

    it('should require invoice number when type is supplier invoice', () => {
      component.invoiceForm.patchValue({
        type: 'SUPPLIER_INVOICE',
        invoiceNumber: ''
      });
      const invoiceNumberCtrl = component.invoiceForm.get('invoiceNumber');
      expect(invoiceNumberCtrl?.hasError('required')).toBeTrue();
      expect(component.isCurrentTypeSupplierInvoice).toBeTrue();
    });

    it('should allow arbitrary invoice number format without INV- for supplier invoice', () => {
      component.invoiceForm.patchValue({
        type: 'SUPPLIER_INVOICE',
        invoiceNumber: 'BILL-OCT-9988'
      });
      const invoiceNumberCtrl = component.invoiceForm.get('invoiceNumber');
      expect(invoiceNumberCtrl?.valid).toBeTrue();
      expect(invoiceNumberCtrl?.hasError('invalidPrefix')).toBeFalse();
    });

    it('should switch validation dynamically when toggling between customer and supplier invoice types', () => {
      // Start as Customer Invoice with arbitrary number (invalid prefix)
      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE',
        invoiceNumber: 'VENDOR-BILL-01'
      });
      expect(component.invoiceForm.get('invoiceNumber')?.hasError('invalidPrefix')).toBeTrue();

      // Switch to Supplier Invoice (now arbitrary number is valid)
      component.invoiceForm.patchValue({
        type: 'SUPPLIER_INVOICE'
      });
      expect(component.invoiceForm.get('invoiceNumber')?.valid).toBeTrue();

      // Clear value on Supplier Invoice (now required error)
      component.invoiceForm.patchValue({
        invoiceNumber: ''
      });
      expect(component.invoiceForm.get('invoiceNumber')?.hasError('required')).toBeTrue();

      // Switch back to Customer Invoice (blank is now valid/optional)
      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE'
      });
      expect(component.invoiceForm.get('invoiceNumber')?.valid).toBeTrue();
    });
  });

  describe('Issue Date and Due Date Constraints', () => {
    it('should set minDueDate based on issue date', () => {
      const testIssueDate = new Date('2026-11-06T00:00:00');
      component.invoiceForm.patchValue({
        date: testIssueDate
      });
      expect(component.minDueDate.getTime()).toBeLessThanOrEqual(testIssueDate.getTime() + 1000);
    });

    it('should invalidate due date if earlier than issue date', () => {
      component.invoiceForm.patchValue({
        date: new Date('2026-11-06'),
        dueDate: new Date('2025-08-01')
      });
      component.validateInvoiceDates();

      const dueDateCtrl = component.invoiceForm.get('dueDate');
      expect(dueDateCtrl?.hasError('dueDateBeforeIssueDate')).toBeTrue();
    });

    it('should validate due date if equal to or after issue date', () => {
      component.invoiceForm.patchValue({
        date: new Date('2026-11-06'),
        dueDate: new Date('2026-12-06')
      });
      component.validateInvoiceDates();

      const dueDateCtrl = component.invoiceForm.get('dueDate');
      expect(dueDateCtrl?.hasError('dueDateBeforeIssueDate')).toBeFalse();
    });
  });

  describe('Predefined Line Items Selection & Overrides', () => {
    it('should auto-populate description, quantity, price, and account and recalculate totals on item select', () => {
      expect(component.catalogLineItems.length).toBe(1);
      const row = component.lineItems[0];
      expect(row.lineItemId).toBeNull();

      component.onCatalogItemSelect(row, 'cat-1');

      expect(row.lineItemId).toBe('cat-1');
      expect(row.itemCode).toBe('WEB-01');
      expect(row.itemName).toBe('Web Development');
      expect(row.description).toBe('Custom web engineering');
      expect(row.quantity).toBe(2);
      expect(row.price).toBe(120);
      expect(row.account).toBe('410');
      expect(row.amount).toBe(240);
      expect(component.subTotal).toBe(240);
      expect(component.totalTax).toBe(36); // 15% exclusive
      expect(component.grandTotal).toBe(276);
    });

    it('should allow overriding price after item selection and send lineItemId with overridden values on save', () => {
      mockInvoiceService.createInvoice.and.returnValue(
        of({ success: true, message: 'Created', response: 200 } as any)
      );

      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE',
        contact: 'c-cust',
        status: 'DRAFT',
        lineAmountTypes: 'EXCLUSIVE'
      });

      const row = component.lineItems[0];
      component.onCatalogItemSelect(row, 'cat-1');
      row.price = 150; // user overrides default price 120 -> 150
      component.onItemChange(row);

      expect(row.amount).toBe(300);
      expect(component.subTotal).toBe(300);

      component.saveInvoice('DRAFT');

      expect(mockInvoiceService.createInvoice).toHaveBeenCalledWith(
        jasmine.objectContaining({
          lineItems: [
            jasmine.objectContaining({
              lineItemId: 'cat-1',
              description: 'Custom web engineering',
              quantity: 2,
              unitAmount: 150,
              accountCode: '410'
            })
          ]
        })
      );
    });

    it('should block saving when an invoice row does not have a predefined item selected', () => {
      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE',
        contact: 'c-cust',
        status: 'DRAFT'
      });

      // Row 0 still has lineItemId = null
      component.saveInvoice('DRAFT');

      expect(mockInvoiceService.createInvoice).not.toHaveBeenCalled();
    });

    it('should open the closeable no-line-items dialog when organization has no predefined line items', () => {
      expect(component.showNoLineItemsDialog).toBeFalse();

      mockLineItemService.getAll.and.returnValue(
        of({
          success: true,
          message: 'Success',
          response: 200,
          data: []
        } as any)
      );

      component.loadCatalogLineItems();

      expect(component.showNoLineItemsDialog).toBeTrue();

      component.closeNoLineItemsDialog();
      expect(component.showNoLineItemsDialog).toBeFalse();
    });
  });

  describe('Payment Terms Default Due Date Calculation', () => {
    it('should apply organization sales terms and prefer contact-level override when contact has custom terms', () => {
      component.types = [
        { code: 'CUSTOMER_INVOICE', name: 'Customer Invoice (Sales)' },
        { code: 'SUPPLIER_INVOICE', name: 'Supplier Invoice (Bills)' }
      ];
      component.contacts = [
        ...component.contacts,
        {
          id: 'c-custom',
          name: 'Custom Terms Client',
          isCustomer: true,
          isSupplier: false,
          typeLabel: 'Customer',
          typeInitials: 'CT',
          displayName: 'Custom Terms Client (CT)',
          paymentTerms: {
            sales: { day: 14, type: PaymentTermTypes.DAYSAFTERBILLDATE },
            bills: null
          }
        }
      ];

      component.invoiceForm.patchValue({
        type: 'CUSTOMER_INVOICE',
        date: new Date(2026, 11, 1),
        contact: 'c-cust'
      });

      const orgDue = component.invoiceForm.get('dueDate')?.value as Date;
      expect(orgDue.getFullYear()).toBe(2027);
      expect(orgDue.getMonth()).toBe(0);
      expect(orgDue.getDate()).toBe(20);

      component.invoiceForm.patchValue({ contact: 'c-custom' });
      const contactDue = component.invoiceForm.get('dueDate')?.value as Date;
      expect(contactDue.getFullYear()).toBe(2026);
      expect(contactDue.getMonth()).toBe(11);
      expect(contactDue.getDate()).toBe(15);
    });
  });
});
