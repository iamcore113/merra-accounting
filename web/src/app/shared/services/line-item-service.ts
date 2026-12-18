import { HttpClient, HttpContext } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { LINE_ITEMS_URL, LINE_ITEM_BY_ID_URL } from '../api/invoice';
import { IS_AUTHENTICATED } from '../context/auth.token';
import { SuccessResponse } from '../models/api_response';
import { CatalogLineItem, CatalogLineItemRequest } from '../models/line-item';

@Injectable({
  providedIn: 'root',
})
export class LineItemService {
  private readonly http = inject(HttpClient);

  getAll(): Observable<SuccessResponse<CatalogLineItem[]>> {
    return this.http.get<SuccessResponse<CatalogLineItem[]>>(LINE_ITEMS_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  create(payload: CatalogLineItemRequest): Observable<SuccessResponse<CatalogLineItem>> {
    return this.http.post<SuccessResponse<CatalogLineItem>>(LINE_ITEMS_URL, payload, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  update(id: string, payload: CatalogLineItemRequest): Observable<SuccessResponse<CatalogLineItem>> {
    return this.http.put<SuccessResponse<CatalogLineItem>>(LINE_ITEM_BY_ID_URL(id), payload, {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }

  delete(id: string): Observable<SuccessResponse<void>> {
    return this.http.delete<SuccessResponse<void>>(LINE_ITEM_BY_ID_URL(id), {
      context: new HttpContext().set(IS_AUTHENTICATED, true),
    });
  }
}
