import { PaymentTerms } from './organization';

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
	paymentTerms?: PaymentTerms | null;
}

export type ContactsByOrganizationList = ContactsByOrganizationResponse[];

export interface ContactsPageResponse {
	items: ContactsByOrganizationResponse[];
	totalElements: number;
	totalPages: number;
	page: number;
	size: number;
}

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
	paymentTerms?: PaymentTerms | null;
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
	paymentTerms?: PaymentTerms | null;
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
	paymentTerms?: PaymentTerms | null;
}

export type ContactImportDuplicateStrategy = 'SKIP' | 'FAIL';

export interface ImportColumnDto {
	index: number;
	header: string;
	sampleValues: string[];
}

export interface ImportTargetFieldDto {
	key: string;
	label: string;
	required: boolean;
	maxLength: number;
	description: string;
}

export interface ContactImportParseResponse {
	fileName: string;
	fileType: 'XLSX' | 'XLS' | 'CSV';
	sheetNames: string[];
	selectedSheet: string;
	headerRowIndex: number;
	columns: ImportColumnDto[];
	targetFields: ImportTargetFieldDto[];
	suggestedMappings: Record<string, number>;
	rows: Record<number, string>[];
	totalRows: number;
	maxRows: number;
	truncated: boolean;
}

export interface ContactImportRowCandidate {
	rowNumber: number;
	name?: string | null;
	firstName?: string | null;
	lastName?: string | null;
	emailAddress?: string | null;
	ccEmail?: string | null;
	accountNumber?: string | null;
	relationship?: string | null;
	isCustomer?: string | null;
	isSupplier?: string | null;
	taxNumber?: string | null;
	companyNumber?: string | null;
	contactStatus?: string | null;
	excludeFromInvoiceReminders?: string | null;
}

export interface ContactImportPreviewRequest {
	rows: ContactImportRowCandidate[];
	defaultIsCustomer: boolean;
	defaultIsSupplier: boolean;
	defaultContactStatus: string;
	duplicateStrategy: ContactImportDuplicateStrategy;
}

export interface ContactImportPreviewRow {
	rowNumber: number;
	name: string | null;
	firstName: string | null;
	lastName: string | null;
	emailAddress: string | null;
	ccEmail: string | null;
	accountNumber: string | null;
	isCustomer: boolean;
	isSupplier: boolean;
	relationshipLabel: string;
	taxNumber: string | null;
	companyNumber: string | null;
	contactStatus: string;
	excludeFromInvoiceReminders: boolean;
	status: 'READY' | 'WARNING' | 'DUPLICATE' | 'ERROR';
	duplicate: boolean;
	duplicateFields: string[];
	errors: string[];
	warnings: string[];
	selectable: boolean;
}

export interface ContactImportPreviewResponse {
	rows: ContactImportPreviewRow[];
	totalRows: number;
	readyCount: number;
	warningCount: number;
	duplicateCount: number;
	errorCount: number;
}

export interface ContactImportCommitRequest {
	rows: ContactImportRowCandidate[];
	defaultIsCustomer: boolean;
	defaultIsSupplier: boolean;
	defaultContactStatus: string;
	duplicateStrategy: ContactImportDuplicateStrategy;
}

export interface ContactImportRowResult {
	rowNumber: number;
	name: string | null;
	accountNumber: string | null;
	outcome: 'IMPORTED' | 'SKIPPED' | 'FAILED';
	contactId: string | null;
	message: string;
}

export interface ContactImportCommitResponse {
	importedCount: number;
	skippedCount: number;
	failedCount: number;
	results: ContactImportRowResult[];
}

export interface ContactDeleteCheckResponse {
	canDelete: boolean;
	customerInvoiceCount: number;
	supplierInvoiceCount: number;
	invoiceReminderLogCount: number;
	totalLinkedRecords: number;
	reason: string | null;
}
