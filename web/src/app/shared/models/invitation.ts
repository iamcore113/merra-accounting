export interface CreateInvitationRequest {
  inviteeEmail: string;
  role: string;
  sendEmail: boolean;
}

export interface InvitationResponse {
  id: string;
  organizationId: string;
  organizationDisplayName: string;
  organizationLegalName: string;
  inviteeEmail: string;
  role: string;
  invitationToken: string;
  invitationLink: string;
  emailSent: boolean;
  isActive: boolean;
  expiresAt?: string;
  createdAt?: string;
}

export interface VerifyInvitationResponse {
  valid: boolean;
  message: string;
  inviteeEmail?: string;
  organizationId?: string;
  organizationDisplayName?: string;
  organizationLegalName?: string;
  role?: string;
  expiresAt?: string;
  accountExists?: boolean;
  organizationLogoDataUrl?: string | null;
}

export interface AcceptInvitationRequest {
  token: string;
}

export interface RegisterAndAcceptInvitationRequest {
  token: string;
  email: string;
  firstName: string;
  lastName: string;
  gender: string;
  password: string;
}

export interface AcceptInvitationResponse {
  organizationId: string;
  organizationDisplayName: string;
  organizationLegalName: string;
  role: string;
  message: string;
  accessToken?: string;
  refreshToken?: string;
}

export interface OrganizationRoleOption {
  label: string;
  value: string;
  description: string;
}

export const ORGANIZATION_INVITATION_ROLES: OrganizationRoleOption[] = [
  {
    label: 'Administrator',
    value: 'ADMINISTRATOR',
    description: 'Full access to the organization.',
  },
  {
    label: 'Standard',
    value: 'STANDARD',
    description: 'Access to most everyday accounting operations, with some restrictions.',
  },
  {
    label: 'Sales',
    value: 'SALES',
    description: 'Handles customer invoices, quotes and related sales transactions.',
  },
  {
    label: 'Purchases',
    value: 'PURCHASES',
    description: 'Handles supplier bills and purchase transactions.',
  },
  {
    label: 'Sales and Purchases',
    value: 'SALES_AND_PURCHASES',
    description: 'Handles both sales and purchasing operations.',
  },
  {
    label: 'Draft Sales and Purchases',
    value: 'DRAFT_SALES_AND_PURCHASES',
    description: 'Can create draft transactions but cannot approve them.',
  },
  {
    label: 'Viewer',
    value: 'VIEWER',
    description: 'Can view information but cannot create or edit transactions.',
  },
];
