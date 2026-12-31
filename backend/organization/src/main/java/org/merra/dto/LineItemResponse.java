package org.merra.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record LineItemResponse(
		UUID id,
		String itemCode,
		String name,
		String description,
		BigDecimal quantity,
		BigDecimal unitAmount,
		String accountCode,
		String accountName,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt) {
}
