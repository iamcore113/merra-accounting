import { HttpClient, HttpContext } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  INVOICE_METADATA_URL,
  CHECK_INVOICE_NUMBER_URL,
  CREATE_INVOICE_URL,
  ALL_INVOICES_URL,
  GET_INVOICE_BY_ID_URL,
  UPDATE_INVOICE_URL,
  UPDATE_INVOICE_STATUS_URL,
  DELETE_INVOICE_URL,
  IMPORT_INVOICES_PARSE,
  IMPORT_INVOICES_PREVIEW,
  IMPORT_INVOICES_COMMIT,
  IMPORT_INVOICES_TEMPLATE,
} from '../api/invoice';
import { IS_AUTHENTICATED } from '../context/auth.token';
import { Config, SuccessResponse } from '../models/api_response';
import {
  InvoiceDetailResponse,
  InvoiceImportCommitRequest,
  InvoiceImportCommitResponse,
  InvoiceImportParseResponse,
  InvoiceImportPreviewRequest,
  InvoiceImportPreviewResponse,
  InvoiceListItem,
  InvoiceMetaDataResponse,
} from '../models/invoice';

@Injectable({
  providedIn: 'root',
})
export class InvoiceService {
  private readonly http = inject(HttpClient);

  getInvoiceMetadata(): Observable<SuccessResponse<InvoiceMetaDataResponse>> {
    return this.http.get<SuccessResponse<InvoiceMetaDataResponse>>(INVOICE_METADATA_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  checkInvoiceNumberExists(invoiceNumber: string): Observable<SuccessResponse<boolean>> {
    return this.http.get<SuccessResponse<boolean>>(CHECK_INVOICE_NUMBER_URL, {
      params: { invoiceNumber },
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  createInvoice(payload: any): Observable<Config> {
    return this.http.post<Config>(CREATE_INVOICE_URL, payload, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  getAllInvoices(): Observable<SuccessResponse<InvoiceListItem[]>> {
    return this.http.get<SuccessResponse<InvoiceListItem[]>>(ALL_INVOICES_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  getInvoiceById(id: string): Observable<SuccessResponse<InvoiceDetailResponse>> {
    return this.http.get<SuccessResponse<InvoiceDetailResponse>>(GET_INVOICE_BY_ID_URL(id), {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  updateInvoice(id: string, payload: any): Observable<SuccessResponse<InvoiceDetailResponse>> {
    return this.http.put<SuccessResponse<InvoiceDetailResponse>>(UPDATE_INVOICE_URL(id), payload, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  updateInvoiceStatus(id: string, status: string): Observable<SuccessResponse<any>> {
    return this.http.patch<SuccessResponse<any>>(UPDATE_INVOICE_STATUS_URL(id), null, {
      params: { status },
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  deleteInvoice(id: string): Observable<SuccessResponse<void>> {
    return this.http.delete<SuccessResponse<void>>(DELETE_INVOICE_URL(id), {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  parseInvoiceImportFile(
    file: File,
    sheetName?: string,
    headerRowIndex = 1
  ): Observable<SuccessResponse<InvoiceImportParseResponse>> {
    const formData = new FormData();
    formData.append('file', file);
    if (sheetName) {
      formData.append('sheetName', sheetName);
    }
    formData.append('headerRowIndex', String(headerRowIndex));
    return this.http.post<SuccessResponse<InvoiceImportParseResponse>>(IMPORT_INVOICES_PARSE, formData, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  previewInvoiceImport(
    request: InvoiceImportPreviewRequest
  ): Observable<SuccessResponse<InvoiceImportPreviewResponse>> {
    return this.http.post<SuccessResponse<InvoiceImportPreviewResponse>>(IMPORT_INVOICES_PREVIEW, request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  commitInvoiceImport(
    request: InvoiceImportCommitRequest
  ): Observable<SuccessResponse<InvoiceImportCommitResponse>> {
    return this.http.post<SuccessResponse<InvoiceImportCommitResponse>>(IMPORT_INVOICES_COMMIT, request, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  downloadInvoiceImportTemplate(): Observable<Blob> {
    return this.http.get(IMPORT_INVOICES_TEMPLATE, {
      responseType: 'blob',
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }
}
