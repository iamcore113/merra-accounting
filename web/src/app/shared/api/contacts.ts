import { BASE_URL } from "./base";

const CONTACTS_URL = `${BASE_URL}business/contact/`
export const ORGANIZATION_CONTACTS = `${CONTACTS_URL}all`
export const ORGANIZATION_CONTACTS_PAGED = `${CONTACTS_URL}paged`
export const CREATE_CONTACT = `${CONTACTS_URL}new`
export const CHECK_CONTACT_ACCOUNT_NUMBER = `${CONTACTS_URL}check-account-number`
export const CONTACT_DETAILS = (id: string) => `${CONTACTS_URL}${id}`
export const CONTACT_DELETE_CHECK = (id: string) => `${CONTACTS_URL}${id}/delete-check`
export const IMPORT_CONTACTS_PARSE = `${CONTACTS_URL}import/parse`
export const IMPORT_CONTACTS_PREVIEW = `${CONTACTS_URL}import/preview`
export const IMPORT_CONTACTS_COMMIT = `${CONTACTS_URL}import/commit`
export const IMPORT_CONTACTS_TEMPLATE = `${CONTACTS_URL}import/template`
