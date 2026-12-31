package org.merra.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record LineItemRequest(
		@Size(max = 50, message = "Item code must not exceed 50 characters.") String itemCode,
		@NotBlank(message = "Item name is required.") @Size(max = 150, message = "Item name must not exceed 150 characters.") String name,
		@NotBlank(message = "Description is required.") @Size(max = 1000, message = "Description must not exceed 1000 characters.") String description,
		@NotNull(message = "Default quantity is required.") @DecimalMin(value = "1.0", message = "Default quantity must be at least 1.") @Digits(integer = 8, fraction = 2) BigDecimal quantity,
		@NotNull(message = "Unit price is required.") @DecimalMin(value = "0.0", message = "Unit price cannot be negative.") @Digits(integer = 17, fraction = 2) BigDecimal unitAmount,
		@NotBlank(message = "Account code is required.") @Size(max = 100, message = "Account code must not exceed 100 characters.") String accountCode) {
}
