export interface InvoiceReminderSettingsResponse {
  organizationId: string;
  enabled: boolean;
  daysBeforeDue: number;
  excludedCustomerCount: number;
  totalCustomerCount: number;
}

export interface UpdateInvoiceReminderSettingsRequest {
  enabled: boolean;
  daysBeforeDue: number;
}

export interface InvoiceReminderContactResponse {
  contactId: string;
  name: string;
  emailAddress?: string | null;
  accountNumber?: string | null;
  contactStatus: string;
  isTenant: boolean;
  counterPartyId?: string | null;
  counterPartyName?: string | null;
  excludeFromInvoiceReminders: boolean;
}
