package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Pagina de pagos de la bandeja de la plataforma")
public record IntentoDePagoPageResponse(
		@Schema(description = "Pagos de esta pagina, los mas nuevos primero")
		List<IntentoDePagoDePlataformaResponse> content,
		@Schema(description = "Numero de pagina, base cero", example = "0") int page,
		@Schema(description = "Elementos por pagina", example = "10") int size,
		@Schema(description = "Total que cumple el filtro", example = "4") long totalElements,
		@Schema(description = "Total de paginas", example = "1") int totalPages,
		@Schema(description = "Pagos A_REVISAR en total, sin filtro: el numero de la bandeja", example = "2")
		long aRevisar) {
}
