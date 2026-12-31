import { BASE_URL } from "./base";

const ORGANIZATION_URL: string = `${BASE_URL}business/organization/`
const ORGANIZATION_USER_URL: string = `${BASE_URL}business/organization/user/`
const ORGANIZATION_METADATA: string = `${BASE_URL}metadata/organization/`
export const GET_ORGANIZATION_USER_BY_ID: string = `${ORGANIZATION_URL}users/`
export const CREATE_ORGANIZATION: string = `${ORGANIZATION_URL}new`
export const CURRENT_ORGANIZATION: string = `${ORGANIZATION_URL}current`
export const ORGANIZATION_MEMBERS_URL: string = `${ORGANIZATION_URL}members`
export const CURRENT_ORGANIZATION_UPDATE: string = `${ORGANIZATION_URL}update`
export const ORGANIZATION_PAYMENT_TERMS_URL: string = `${ORGANIZATION_URL}payment-terms`
export const ORGANIZATION_PROFILE_IMAGE: string = `${ORGANIZATION_URL}profile-image`
export const SELECT_ORGANIZATION: string = `${ORGANIZATION_URL}select/`
export const ORGANIZATION_AFFILIATIONS_URL: string = `${BASE_URL}organization/affiliations/`
export const ORGANIZATION_METADATA_URL: string = ORGANIZATION_METADATA
export const AUTHENTICATED_USER_DETAILS: string = `${ORGANIZATION_USER_URL}details`
export const AUTHENTICATED_USER_UPDATE_PROFILE: string = `${ORGANIZATION_USER_URL}update`
export const AUTHENTICATED_USER_PROFILE_IMAGE: string = `${ORGANIZATION_USER_URL}profile-image`
export const INVOICE_REMINDER_SETTINGS_URL: string = `${ORGANIZATION_URL}invoice-reminders/settings`
export const INVOICE_REMINDER_CONTACTS_URL: string = `${ORGANIZATION_URL}invoice-reminders/contacts`
