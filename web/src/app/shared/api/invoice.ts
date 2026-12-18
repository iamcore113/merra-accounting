import { BASE_URL } from "./base";

const INVOICE_ENDPOINT: string = `${BASE_URL}business/invoice/`;
export const INVOICE_METADATA_URL: string = `${INVOICE_ENDPOINT}metadata`;
export const CREATE_INVOICE_URL: string = `${INVOICE_ENDPOINT}new`;
export const CHECK_INVOICE_NUMBER_URL: string = `${INVOICE_ENDPOINT}check-invoice-number`;
export const ALL_INVOICES_URL: string = `${INVOICE_ENDPOINT}all`;
export const GET_INVOICE_BY_ID_URL = (id: string): string => `${INVOICE_ENDPOINT}${id}`;
export const UPDATE_INVOICE_URL = (id: string): string => `${INVOICE_ENDPOINT}${id}`;
export const UPDATE_INVOICE_STATUS_URL = (id: string): string => `${INVOICE_ENDPOINT}${id}/status`;
export const DELETE_INVOICE_URL = (id: string): string => `${INVOICE_ENDPOINT}${id}`;
export const LINE_ITEMS_URL: string = `${INVOICE_ENDPOINT}line-items`;
export const LINE_ITEM_BY_ID_URL = (id: string): string => `${INVOICE_ENDPOINT}line-items/${id}`;
