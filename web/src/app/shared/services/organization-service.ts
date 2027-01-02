import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import {
  CREATE_ORGANIZATION,
  ORGANIZATION_METADATA_URL,
  CURRENT_ORGANIZATION,
  ORGANIZATION_MEMBERS_URL,
  CURRENT_ORGANIZATION_UPDATE,
  ORGANIZATION_PAYMENT_TERMS_URL,
  SELECT_ORGANIZATION,
  ORGANIZATION_AFFILIATIONS_URL,
  ORGANIZATION_PROFILE_IMAGE,
} from '../api/organization';
import { Observable, Subject, tap } from 'rxjs';
import { Config } from '../models/api_response';
import { CreateOrganizationRequest, CurrentOrganizationResponse, PaymentTerms } from '../models/organization';
import { HttpContext } from '@angular/common/http';
import { IS_AUTHENTICATED } from '../context/auth.token';
import { COUNTRIES_URL } from '../api/utilities';

@Injectable({
  providedIn: 'root',
})
export class OrganizationService {
  private http = inject(HttpClient);
  private createOrganizationUrl = CREATE_ORGANIZATION;
  private readonly profileImageUpdatedSubject = new Subject<void>();
  readonly profileImageUpdated$ = this.profileImageUpdatedSubject.asObservable();

  createOrganization(req: CreateOrganizationRequest): Observable<Config> {
    return this.http.post<Config>(this.createOrganizationUrl, req, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  getOrganizationMetadata(): Observable<Config> {
    return this.http.get<Config>(ORGANIZATION_METADATA_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  getCurrentOrganization(): Observable<Config> {
    return this.http.get<Config>(CURRENT_ORGANIZATION, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  getOrganizationMembers(): Observable<Config> {
    return this.http.get<Config>(ORGANIZATION_MEMBERS_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  getOrganizationMemberProfileImage(userId: string): Observable<Blob> {
    return this.http.get(`${ORGANIZATION_MEMBERS_URL}/${userId}/profile-image`, {
      responseType: 'blob',
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  updateOrganizationMemberRole(memberId: string, role: string): Observable<Config> {
    return this.http.patch<Config>(`${ORGANIZATION_MEMBERS_URL}/${memberId}/role`, { role }, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  removeOrganizationMember(memberId: string): Observable<Config> {
    return this.http.delete<Config>(`${ORGANIZATION_MEMBERS_URL}/${memberId}`, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  updateCurrentOrganization(req: CurrentOrganizationResponse): Observable<Config> {
    return this.http.put<Config>(CURRENT_ORGANIZATION_UPDATE, req, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  getPaymentTerms(): Observable<Config> {
    return this.http.get<Config>(ORGANIZATION_PAYMENT_TERMS_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  updatePaymentTerms(paymentTerms: PaymentTerms): Observable<Config> {
    return this.http.put<Config>(ORGANIZATION_PAYMENT_TERMS_URL, paymentTerms, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  uploadProfileImage(file: File): Observable<Config> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<Config>(ORGANIZATION_PROFILE_IMAGE, formData, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    }).pipe(
      tap(() => this.profileImageUpdatedSubject.next())
    );
  }

  getProfileImage(): Observable<Blob> {
    return this.http.get(ORGANIZATION_PROFILE_IMAGE, {
      responseType: 'blob',
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  deleteProfileImage(): Observable<Config> {
    return this.http.delete<Config>(ORGANIZATION_PROFILE_IMAGE, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    }).pipe(
      tap(() => this.profileImageUpdatedSubject.next())
    );
  }

  getAffiliatedOrganizationProfileImage(organizationId: string): Observable<Blob> {
    return this.http.get(`${ORGANIZATION_AFFILIATIONS_URL}${organizationId}/profile-image`, {
      responseType: 'blob',
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  getUserOrganizationAffiliations(): Observable<Config> {
    return this.http.get<Config>(ORGANIZATION_AFFILIATIONS_URL, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }

  selectOrganization(organizationId: string): Observable<Config> {
    return this.http.post<Config>(`${SELECT_ORGANIZATION}${organizationId}`, {}, {
      context: new HttpContext().set(IS_AUTHENTICATED, true)
    });
  }
}
