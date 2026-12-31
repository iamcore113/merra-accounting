import { HttpClient, HttpContext } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  INVOICE_REMINDER_CONTACTS_URL,
  INVOICE_REMINDER_SETTINGS_URL,
} from '../api/organization';
import { IS_AUTHENTICATED } from '../context/auth.token';
import { Config } from '../models/api_response';
import { UpdateInvoiceReminderSettingsRequest } from '../models/invoice-reminders';

@Injectable({
  providedIn: 'root',
})
export class InvoiceReminderService {
  private readonly http = inject(HttpClient);

  getSettings(): Observable<Config> {
    return this.http.get<Config>(INVOICE_REMINDER_SETTINGS_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  updateSettings(request: UpdateInvoiceReminderSettingsRequest): Observable<Config> {
    return this.http.put<Config>(INVOICE_REMINDER_SETTINGS_URL, request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  getCustomerContacts(): Observable<Config> {
    return this.http.get<Config>(INVOICE_REMINDER_CONTACTS_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  setContactExclusion(contactId: string, excluded: boolean): Observable<Config> {
    return this.http.patch<Config>(
      `${INVOICE_REMINDER_CONTACTS_URL}/${contactId}/exclusion`,
      { excluded },
      { context: new HttpContext().set(IS_AUTHENTICATED, true) }
    );
  }

  bulkSetContactExclusions(excludedContactIds: string[]): Observable<Config> {
    return this.http.put<Config>(
      `${INVOICE_REMINDER_CONTACTS_URL}/exclusions`,
      { excludedContactIds },
      { context: new HttpContext().set(IS_AUTHENTICATED, true) }
    );
  }
}
