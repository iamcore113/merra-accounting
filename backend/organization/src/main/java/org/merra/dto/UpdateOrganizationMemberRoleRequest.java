package org.merra.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateOrganizationMemberRoleRequest(
		@NotBlank(message = "Role cannot be blank.") String role) {
}
