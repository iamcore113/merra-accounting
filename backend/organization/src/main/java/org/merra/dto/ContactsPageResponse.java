package org.merra.dto;

import java.util.List;

public record ContactsPageResponse(
		List<ContactsByOrganizationResponse> items,
		long totalElements,
		int totalPages,
		int page,
		int size
) {}
