export type NotificationScope = 'USER' | 'ORGANIZATION';

export type NotificationType =
  | 'ACCOUNT_SETUP_COMPLETED'
  | 'ORGANIZATION_CREATED'
  | 'ORGANIZATION_INVITATION'
  | 'ORGANIZATION_MEMBER_REMOVED'
  | 'ORGANIZATION_ROLE_CHANGED'
  | 'INVOICE_REMINDER';

export interface NotificationItem {
  id: string;
  scope: NotificationScope;
  type: NotificationType;
  title: string;
  message: string;
  organizationId?: string | null;
  metadata?: Record<string, unknown>;
  read: boolean;
  readAt?: string | null;
  createdAt: string;
}

export interface NotificationFeedResponse {
  notifications: NotificationItem[];
  unreadCount: number;
  totalElements: number;
  page: number;
  size: number;
}

export interface UnreadNotificationCountResponse {
  unreadCount: number;
}
