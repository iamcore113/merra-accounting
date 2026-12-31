import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import {
  NOTIFICATIONS_BASE_URL,
  NOTIFICATIONS_READ_ALL_URL,
  NOTIFICATIONS_UNREAD_COUNT_URL,
} from '../api/notifications';
import { IS_AUTHENTICATED } from '../context/auth.token';
import { Config } from '../models/api_response';
import {
  NotificationFeedResponse,
  NotificationItem,
  UnreadNotificationCountResponse,
} from '../models/notifications';

@Injectable({
  providedIn: 'root',
})
export class NotificationService {
  private readonly http = inject(HttpClient);

  readonly notifications = signal<NotificationItem[]>([]);
  readonly unreadCount = signal<number>(0);
  readonly isLoading = signal<boolean>(false);

  getNotifications(
    scope: 'ALL' | 'USER' | 'ORGANIZATION' = 'ALL',
    unreadOnly = false,
    page = 0,
    size = 20
  ): Observable<Config> {
    this.isLoading.set(true);
    const params = new HttpParams()
      .set('scope', scope)
      .set('unreadOnly', String(unreadOnly))
      .set('page', String(page))
      .set('size', String(size));

    return this.http
      .get<Config>(NOTIFICATIONS_BASE_URL, {
        params,
        context: new HttpContext().set(IS_AUTHENTICATED, true),
      })
      .pipe(
        tap({
          next: (res) => {
            this.isLoading.set(false);
            if (res.success && 'data' in res && res.data) {
              const feed = res.data as NotificationFeedResponse;
              this.notifications.set(feed.notifications || []);
              this.unreadCount.set(feed.unreadCount ?? 0);
            }
          },
          error: () => {
            this.isLoading.set(false);
          },
        })
      );
  }

  refreshUnreadCount(): Observable<Config> {
    return this.http
      .get<Config>(NOTIFICATIONS_UNREAD_COUNT_URL, {
        context: new HttpContext().set(IS_AUTHENTICATED, true),
      })
      .pipe(
        tap((res) => {
          if (res.success && 'data' in res && res.data) {
            const payload = res.data as UnreadNotificationCountResponse;
            this.unreadCount.set(payload.unreadCount ?? 0);
          }
        })
      );
  }

  markAsRead(notificationId: string): Observable<Config> {
    return this.http
      .patch<Config>(
        `${NOTIFICATIONS_BASE_URL}/${notificationId}/read`,
        {},
        { context: new HttpContext().set(IS_AUTHENTICATED, true) }
      )
      .pipe(
        tap((res) => {
          if (res.success) {
            let decremented = false;
            this.notifications.update((list) =>
              list.map((item) => {
                if (item.id === notificationId && !item.read) {
                  decremented = true;
                  return { ...item, read: true };
                }
                return item;
              })
            );
            if (decremented) {
              this.unreadCount.update((c) => Math.max(0, c - 1));
            }
          }
        })
      );
  }

  markAllAsRead(scope: 'ALL' | 'USER' | 'ORGANIZATION' = 'ALL'): Observable<Config> {
    const params = new HttpParams().set('scope', scope);
    return this.http
      .patch<Config>(
        NOTIFICATIONS_READ_ALL_URL,
        {},
        {
          params,
          context: new HttpContext().set(IS_AUTHENTICATED, true),
        }
      )
      .pipe(
        tap((res) => {
          if (res.success) {
            this.notifications.update((list) =>
              list.map((item) => {
                if (scope === 'ALL' || item.scope === scope) {
                  return { ...item, read: true };
                }
                return item;
              })
            );
            const remainingUnread = this.notifications().filter((n) => !n.read).length;
            this.unreadCount.set(scope === 'ALL' ? 0 : remainingUnread);
          }
        })
      );
  }

  dismissNotification(notificationId: string): Observable<Config> {
    return this.http
      .delete<Config>(`${NOTIFICATIONS_BASE_URL}/${notificationId}`, {
        context: new HttpContext().set(IS_AUTHENTICATED, true),
      })
      .pipe(
        tap((res) => {
          if (res.success) {
            const target = this.notifications().find((n) => n.id === notificationId);
            this.notifications.update((list) => list.filter((n) => n.id !== notificationId));
            if (target && !target.read) {
              this.unreadCount.update((c) => Math.max(0, c - 1));
            }
          }
        })
      );
  }
}
