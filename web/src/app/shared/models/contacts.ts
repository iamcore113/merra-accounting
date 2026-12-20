// Corresponds to: backend/organization/src/main/java/org/merra/dto/ContactsByOrganizationResponse.java
export interface ContactsByOrganizationResponse {
	organizationName?: string;
	contactId: string;
	contactName: string;
	accountNumber?: string | null;
	emailAddress?: string | null;
	ccEmail?: string | null;
	isSupplier: boolean;
	isCustomer: boolean;
	status?: string;
	isTenant?: boolean;
	counterPartyId?: string | null;
	counterPartyName?: string | null;
	counterpartyKey?: string | null;
	excludeFromInvoiceReminders?: boolean;
}

export type ContactsByOrganizationList = ContactsByOrganizationResponse[];

export interface CreateContactRequest {
	name: string;
	firstName?: string;
	lastName?: string;
	emailAddress?: string;
	ccEmail?: string;
	accountNumber?: string;
	isSupplier?: boolean;
	isCustomer?: boolean;
	taxNumber?: string;
	companyNumber?: string;
	contactStatus?: string;
	isTenant?: boolean;
	counterpartyKey?: string | null;
	excludeFromInvoiceReminders?: boolean;
}

export interface ContactResponse {
	contactId: string;
	contactName: string;
}

export interface ContactAccountNumberExistsResponse {
	accountNumber: string;
	exists: boolean;
}

export interface ContactDetailResponse {
	contactId: string;
	name: string;
	firstName?: string | null;
	lastName?: string | null;
	emailAddress?: string | null;
	ccEmail?: string | null;
	accountNumber?: string | null;
	isSupplier: boolean;
	isCustomer: boolean;
	taxNumber?: string | null;
	companyNumber?: string | null;
	contactStatus: string;
	isTenant?: boolean;
	counterPartyId?: string | null;
	counterPartyName?: string | null;
	counterpartyKey?: string | null;
	excludeFromInvoiceReminders?: boolean;
	createdAt?: string | null;
	updatedAt?: string | null;
}

export interface UpdateContactRequest {
	name: string;
	firstName?: string | null;
	lastName?: string | null;
	emailAddress?: string | null;
	ccEmail?: string | null;
	accountNumber?: string | null;
	isSupplier: boolean;
	isCustomer: boolean;
	taxNumber?: string | null;
	companyNumber?: string | null;
	contactStatus: string;
	isTenant?: boolean;
	counterpartyKey?: string | null;
	excludeFromInvoiceReminders?: boolean;
}
