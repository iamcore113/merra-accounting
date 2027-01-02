import { HttpClient, HttpContext } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ORGANIZATION_CONTACTS,
  ORGANIZATION_CONTACTS_PAGED,
  CREATE_CONTACT,
  CHECK_CONTACT_ACCOUNT_NUMBER,
  CONTACT_DETAILS,
  CONTACT_DELETE_CHECK,
  IMPORT_CONTACTS_PARSE,
  IMPORT_CONTACTS_PREVIEW,
  IMPORT_CONTACTS_COMMIT,
  IMPORT_CONTACTS_TEMPLATE,
} from '../api/contacts';
import { IS_AUTHENTICATED } from '../context/auth.token';
import { Config, SuccessResponse } from '../models/api_response';
import {
  CreateContactRequest,
  ContactAccountNumberExistsResponse,
  ContactDeleteCheckResponse,
  ContactDetailResponse,
  UpdateContactRequest,
  ContactsPageResponse,
  ContactImportParseResponse,
  ContactImportPreviewRequest,
  ContactImportPreviewResponse,
  ContactImportCommitRequest,
  ContactImportCommitResponse,
} from '../models/contacts';

@Injectable({
  providedIn: 'root',
})
export class ContactService {
  private readonly http = inject(HttpClient);

  getAllContacts(): Observable<Config> {
    return this.http.get<Config>(ORGANIZATION_CONTACTS, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  getContactsPaged(
    page = 0,
    size = 10,
    search = ''
  ): Observable<SuccessResponse<ContactsPageResponse>> {
    const params: Record<string, string> = {
      page: String(page),
      size: String(size),
    };
    if (search && search.trim()) {
      params['search'] = search.trim();
    }
    return this.http.get<SuccessResponse<ContactsPageResponse>>(ORGANIZATION_CONTACTS_PAGED, {
      params,
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  createContact(request: CreateContactRequest): Observable<Config> {
    return this.http.post<Config>(CREATE_CONTACT, request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  checkAccountNumberExists(accountNumber: string): Observable<SuccessResponse<ContactAccountNumberExistsResponse>> {
    return this.http.get<SuccessResponse<ContactAccountNumberExistsResponse>>(CHECK_CONTACT_ACCOUNT_NUMBER, {
      params: { accountNumber },
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  getContactById(id: string): Observable<SuccessResponse<ContactDetailResponse>> {
    return this.http.get<SuccessResponse<ContactDetailResponse>>(CONTACT_DETAILS(id), {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  updateContact(id: string, request: UpdateContactRequest): Observable<SuccessResponse<ContactDetailResponse>> {
    return this.http.put<SuccessResponse<ContactDetailResponse>>(CONTACT_DETAILS(id), request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  checkContactDeletion(id: string): Observable<SuccessResponse<ContactDeleteCheckResponse>> {
    return this.http.get<SuccessResponse<ContactDeleteCheckResponse>>(CONTACT_DELETE_CHECK(id), {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  deleteContact(id: string): Observable<Config> {
    return this.http.delete<Config>(CONTACT_DETAILS(id), {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  parseContactImportFile(
    file: File,
    sheetName?: string,
    headerRowIndex = 1
  ): Observable<SuccessResponse<ContactImportParseResponse>> {
    const formData = new FormData();
    formData.append('file', file);
    if (sheetName) {
      formData.append('sheetName', sheetName);
    }
    formData.append('headerRowIndex', String(headerRowIndex));
    return this.http.post<SuccessResponse<ContactImportParseResponse>>(IMPORT_CONTACTS_PARSE, formData, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  previewContactImport(
    request: ContactImportPreviewRequest
  ): Observable<SuccessResponse<ContactImportPreviewResponse>> {
    return this.http.post<SuccessResponse<ContactImportPreviewResponse>>(IMPORT_CONTACTS_PREVIEW, request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  commitContactImport(
    request: ContactImportCommitRequest
  ): Observable<SuccessResponse<ContactImportCommitResponse>> {
    return this.http.post<SuccessResponse<ContactImportCommitResponse>>(IMPORT_CONTACTS_COMMIT, request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  downloadContactImportTemplate(): Observable<Blob> {
    return this.http.get(IMPORT_CONTACTS_TEMPLATE, {
      responseType: 'blob',
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }
}
