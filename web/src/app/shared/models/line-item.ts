// Corresponds to: backend/organization/src/main/java/org/merra/dto/LineItemResponse.java
export interface CatalogLineItem {
  id: string;
  itemCode?: string | null;
  name: string;
  description: string;
  quantity: number;
  unitAmount: number;
  accountCode: string;
  accountName?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

// Corresponds to: backend/organization/src/main/java/org/merra/dto/LineItemRequest.java
export interface CatalogLineItemRequest {
  itemCode?: string | null;
  name: string;
  description: string;
  quantity: number;
  unitAmount: number;
  accountCode: string;
}
