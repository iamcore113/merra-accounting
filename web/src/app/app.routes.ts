import { Routes } from '@angular/router';
import { Signup } from './views/signup/signup';
import { Signin } from './views/signin/signin';
import { ForgotPassword } from './views/forgot-password/forgot-password';
import { ResetPassword } from './views/reset-password/reset-password';
import { LinkExpired } from './views/link-expired/link-expired';
import { ConfirmAccount } from './views/confirm-account/confirm-account';
import { AccountNotActivated } from './views/account-not-activated/account-not-activated';
import { VerifyEmail } from './views/verify-email/verify-email';
import { VerifyAccount } from './views/verify-account/verify-account';
import { PersonalDetails } from './views/personal-details/personal-details';
import { OrganizationChoice } from './views/organization-choice/organization-choice';
import { EnterInvitation } from './views/enter-invitation/enter-invitation';
import { CreateOrganization } from './views/create-organization/create-organization';
import { ErrorPage } from './views/error-page/error-page';
import { MainLayout } from './shared/components/main-layout/main-layout';
import { MainHome } from './views/main/main-home/main-home';
import { CompleteOrganizationDetailsForm } from './views/complete-organization-details-form/complete-organization-details-form';
import { NoOrganizationPage } from './views/no-organization-page/no-organization-page';
import { SelectOrganization } from './views/select-organization/select-organization';
import { EnteringWorkspace } from './views/entering-workspace/entering-workspace';
import { LandingPage } from './views/landing-page/landing-page';
import { aUTHGUARDGuard } from './shared/guards/auth-guard-guard';
import { organizationMemberGuard } from './shared/guards/organization-member-guard';
import { organizationMembersGuard } from './shared/guards/organization-members-guard';
import { MainContact } from './views/main/main-contact/main-contact';
import { OfflinePage } from './views/offline-page/offline-page';
import { offlineGuard } from './shared/guards/offline-guard';
import { verifyEmailGuard } from './shared/guards/verify-email-guard';

export const routes: Routes = [
  { path: '', component: LandingPage, title: 'MERRA - Landing Page' },
  { path: 'signin', redirectTo: 'account/signin', pathMatch: 'full' },
  { path: 'login', redirectTo: 'account/signin', pathMatch: 'full' },
  { path: 'offline', component: OfflinePage, canActivate: [offlineGuard], title: 'MERRA - Offline' },
  { path: 'account/signup', component: Signup, title: 'Signup for free | MERRA' },
  { path: 'account/confirm-account', component: ConfirmAccount, title: 'MERRA - Confirm Account Ownership' },
  { path: 'account/confirm-account/:email', component: ConfirmAccount, title: 'MERRA - Confirm Account Ownership' },
  { path: 'account/confirm-ownership', redirectTo: 'account/confirm-account', pathMatch: 'full' },
  { path: 'account/confirm-ownership/:email', redirectTo: 'account/confirm-account/:email', pathMatch: 'full' },
  { path: 'account/not-activated', component: AccountNotActivated, canActivate: [verifyEmailGuard], title: 'MERRA - Account Not Activated' },
  { path: 'account/not-activated/:email', component: AccountNotActivated, canActivate: [verifyEmailGuard], title: 'MERRA - Account Not Activated' },
  { path: 'account/signin', component: Signin, title: 'MERRA - Sign In' },
  { path: 'account/forgot-password', component: ForgotPassword, title: 'MERRA - Forgot Password' },
  { path: 'account/reset-password', component: ResetPassword, title: 'MERRA - Reset Password' },
  { path: 'account/link-expired', component: LinkExpired, title: 'MERRA - Link Expired' },
  { path: 'account/verify-email/:email', component: VerifyEmail, canActivate: [verifyEmailGuard], title: 'Enter PIN code to activate your account | MERRA' },
  { path: 'account/verify', component: VerifyAccount, title: 'Enter PIN code to activate your account | MERRA' },
  { path: 'account/personal-details/:email', component: PersonalDetails, title: 'MERRA - Personal Details' },
  { path: 'account/organization-choice', component: OrganizationChoice, title: 'MERRA - Choose Organization Setup' },
  { path: 'account/organization-choice/:email', component: OrganizationChoice, title: 'MERRA - Choose Organization Setup' },
  { path: 'account/enter-invitation', component: EnterInvitation, title: 'MERRA - Enter Invitation Token' },
  { path: 'account/enter-invitation/:email', component: EnterInvitation, title: 'MERRA - Enter Invitation Token' },
  { path: 'join-organization', component: EnterInvitation, title: 'MERRA - Join Organization' },
  {
    path: 'main',
    component: MainLayout,
    canActivate: [organizationMemberGuard],
    children: [
      {
        path: '',
        loadComponent: () => MainHome,
        title: 'MERRA - Dashboard'
      },
      {
        path: 'profile',
        loadComponent: () => import('./views/main/main-profile/main-profile').then(m => m.MainProfile),
        title: 'MERRA - Profile'
      },
      {
        path: 'organization',
        loadComponent: () => import('./views/main/main-organization/organization-profile/organization-profile').then(m => m.OrganizationProfile),
        title: 'MERRA - Organization'
      },
      {
        path: 'organization/settings',
        loadComponent: () => import('./views/main/main-organization/organization-settings/organization-settings').then(m => m.OrganizationSettings),
        title: 'MERRA - Organization Settings'
      },
      {
        path: 'organization/members',
        canActivate: [organizationMembersGuard],
        loadComponent: () => import('./views/main/main-organization/organization-members/organization-members').then(m => m.OrganizationMembers),
        title: 'MERRA - Manage Organization Members'
      },
      {
        path: 'invoice',
        loadComponent: () => import('./views/main/main-invoice/list-invoice/list-invoice').then(m => m.ListInvoice),
        title: 'MERRA - Invoices'
      },
      {
        path: 'invoice/new',
        loadComponent: () => import('./views/main/main-invoice/new-invoice/new-invoice').then(m => m.NewInvoice),
        title: 'MERRA - New Invoice'
      },
      {
        path: 'invoice/import',
        loadComponent: () => import('./views/main/main-invoice/import-invoices/import-invoices').then(m => m.ImportInvoices),
        title: 'MERRA - Import Invoices'
      },
      {
        path: 'invoice/line-items',
        loadComponent: () => import('./views/main/main-invoice/line-item-configurations/line-item-configurations').then(m => m.LineItemConfigurations),
        title: 'MERRA - Line Item Configurations'
      },
      {
        path: 'invoice/preview',
        loadComponent: () => import('./views/main/main-invoice/invoice-preview/invoice-preview').then(m => m.InvoicePreview),
        title: 'MERRA - Invoice Preview'
      },
      {
        path: 'invoice/preview/:id',
        loadComponent: () => import('./views/main/main-invoice/invoice-preview/invoice-preview').then(m => m.InvoicePreview),
        title: 'MERRA - Invoice Preview'
      },
      {
        path: 'invoice/:id',
        loadComponent: () => import('./views/main/main-invoice/invoice-detail/invoice-detail').then(m => m.InvoiceDetail),
        title: 'MERRA - Invoice Details'
      },
      {
        path: 'contacts',
        loadComponent: () => import('./views/main/main-contact/main-contact').then(m => m.MainContact),
        title: 'MERRA - Contacts'
      },
      {
        path: 'contacts/new',
        loadComponent: () => import('./views/main/main-contact/new-contact/new-contact').then(m => m.NewContact),
        title: 'MERRA - New Contact'
      },
      {
        path: 'contacts/import',
        loadComponent: () => import('./views/main/main-contact/import-contacts/import-contacts').then(m => m.ImportContacts),
        title: 'MERRA - Import Contacts'
      },
      {
        path: 'contacts/:id',
        loadComponent: () => import('./views/main/main-contact/contact-detail/contact-detail').then(m => m.ContactDetail),
        title: 'MERRA - Contact Details'
      },
      {
        path: 'accounts',
        loadComponent: () => import('./views/main/main-accounts/main-accounts').then(m => m.MainAccounts),
        title: 'MERRA - Chart of Accounts'
      },
      {
        path: 'accounts/settings',
        loadComponent: () => import('./views/main/main-accounts/account-settings/account-settings').then(m => m.AccountSettings),
        title: 'MERRA - Chart of Accounts Settings'
      },
      {
        path: 'journals',
        loadComponent: () => import('./views/main/main-journals/main-journals').then(m => m.MainJournals),
        title: 'MERRA - Accounting Journals'
      },
      {
        path: 'network-key',
        redirectTo: 'organization/settings',
        pathMatch: 'full'
      }
    ]
  },
  {
    path: 'entering-workspace',
    component: EnteringWorkspace,
    title: 'MERRA - Entering Workspace'
  },
  {
    path: 'select-organization',
    component: SelectOrganization,
    title: 'MERRA - Select Organization'
  },
  {
    path: 'no-organization',
    component: NoOrganizationPage,
    title: 'MERRA - No Organization'
  },
  {
    path: 'complete-organization-details/:email',
    component: CompleteOrganizationDetailsForm,
    title: 'MERRA - Complete Organization Details'
  },
  {
    path: 'create/organization/:email',
    component: CreateOrganization,
    title: 'MERRA - Create Organization'
  },
  {
    path: 'error',
    component: ErrorPage,
    title: 'MERRA - Error Page'
  }
];
