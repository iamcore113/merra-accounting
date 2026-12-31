// Corresponds to: backend/organization/src/main/java/org/merra/dto/InvoiceMetaDataResponse.java
export interface LineAmountType {
	id: string;
	name: string;
}

export interface InvoiceType {
	id: string;
	name: string;
}

export interface InvoiceStatusCode {
	id: string;
	code: string;
}

export interface InvoiceMetaDataResponse {
	invoiceTypes: InvoiceType[];
	invoiceStatusCodes: InvoiceStatusCode[];
	lineAmountTypes: LineAmountType[];
}

export interface InvoiceListItem {
	id: string;
	invoiceNumber: string;
	type: 'CUSTOMER' | 'SUPPLIER';
	typeName: string;
	contactName: string;
	contactType?: 'CT' | 'SP' | 'BT';
	issueDate: string;
	dueDate: string;
	status: 'DRAFT' | 'APPROVED' | 'PAID' | 'VOIDED' | 'SUBMITTED' | 'AUTHORISED';
	totalAmount: number;
	reference?: string;
}

export interface InvoiceLineItemDetail {
	id?: string;
	lineItemId?: string | null;
	itemCode?: string | null;
	itemName?: string | null;
	description: string;
	quantity: number;
	unitAmount: number;
	lineAmount: number;
	accountCode: string;
	taxType: string;
	taxAmount: number;
	discountRate?: number;
	total: number;
}

export type InvoiceLogoMode = 'MERRA' | 'ORGANIZATION' | 'CUSTOM' | 'NONE';

export interface InvoiceDetailResponse {
	id: string;
	invoiceNumber: string;
	type: 'CUSTOMER' | 'SUPPLIER';
	typeName: string;
	organizationName?: string;
	organizationLegalName?: string;
	organizationEmail?: string;
	organizationPhone?: string;
	organizationWebsite?: string;
	organizationAddress?: string;
	organizationTaxNumber?: string;
	contactId?: string;
	contactName: string;
	contactFirstName?: string;
	contactLastName?: string;
	contactEmail?: string;
	contactPhone?: string;
	contactAddress?: string;
	contactAccountNumber?: string;
	contactTypeInitials?: 'CT' | 'SP' | 'BT';
	date: string;
	dueDate: string;
	lineAmountTypes?: string;
	status: string;
	reference?: string;
	note?: string;
	logoMode?: InvoiceLogoMode;
	customLogo?: string | null;
	subTotal: number;
	totalTax: number;
	grandTotal: number;
	lineItems: InvoiceLineItemDetail[];
}

export type InvoiceImportDuplicateStrategy = 'SKIP' | 'FAIL';

export interface InvoiceImportColumnDto {
	index: number;
	header: string;
	sampleValues: string[];
}

export interface InvoiceImportTargetFieldDto {
	key: string;
	label: string;
	required: boolean;
	maxLength: number | null;
	description: string;
}

export interface InvoiceImportParseResponse {
	fileName: string;
	fileType: string;
	sheetNames: string[];
	selectedSheet: string;
	headerRowIndex: number;
	columns: InvoiceImportColumnDto[];
	targetFields: InvoiceImportTargetFieldDto[];
	suggestedMappings: Record<string, number>;
	rows: Record<number, string>[];
	totalRows: number;
	maxRows: number;
	truncated: boolean;
}

export interface InvoiceImportRowCandidate {
	rowNumber: number;
	invoiceType: string;
	invoiceNumber: string;
	contact: string;
	issueDate: string;
	dueDate: string;
	status: string;
	lineAmountType: string;
	description: string;
	quantity: string;
	unitAmount: string;
	accountCode: string;
	taxType: string;
	discountRate: string;
	reference: string;
	note: string;
}

export interface InvoiceImportPreviewRequest {
	rows: InvoiceImportRowCandidate[];
	defaultInvoiceType?: string | null;
	defaultStatus?: string;
	defaultLineAmountType?: string;
	defaultAccountCode?: string | null;
	duplicateStrategy?: InvoiceImportDuplicateStrategy;
}

export interface InvoiceImportPreviewRow {
	rowNumber: number;
	invoiceType: string;
	invoiceNumber: string | null;
	contact: string | null;
	resolvedContactName: string | null;
	issueDate: string;
	dueDate: string;
	status: string;
	lineAmountType: string;
	description: string | null;
	quantity: number | null;
	unitAmount: number | null;
	accountCode: string | null;
	taxType: string | null;
	discountRate: number | null;
	reference: string | null;
	note: string | null;
	rowStatus: 'READY' | 'WARNING' | 'DUPLICATE' | 'ERROR';
	duplicate: boolean;
	duplicateFields: string[];
	errors: string[];
	warnings: string[];
}

export interface InvoiceImportPreviewResponse {
	totalRows: number;
	readyCount: number;
	warningCount: number;
	duplicateCount: number;
	errorCount: number;
	rows: InvoiceImportPreviewRow[];
}

export interface InvoiceImportCommitRequest {
	rows: InvoiceImportRowCandidate[];
	defaultInvoiceType?: string | null;
	defaultStatus?: string;
	defaultLineAmountType?: string;
	defaultAccountCode?: string | null;
	duplicateStrategy: InvoiceImportDuplicateStrategy;
}

export interface InvoiceImportRowResult {
	rowNumber: number;
	invoiceNumber: string | null;
	invoiceType: string | null;
	contact: string | null;
	outcome: 'IMPORTED' | 'SKIPPED' | 'FAILED';
	message: string;
}

export interface InvoiceImportCommitResponse {
	importedCount: number;
	skippedCount: number;
	failedCount: number;
	results: InvoiceImportRowResult[];
}
