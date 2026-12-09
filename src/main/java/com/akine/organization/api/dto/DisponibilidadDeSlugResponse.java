package com.akine.organization.api.dto;

import com.akine.organization.application.DisponibilidadDeSlug;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Si un subdominio se puede pedir para un centro nuevo. Consultivo: no reserva nada")
public record DisponibilidadDeSlugResponse(
		@Schema(description = "true solo con motivo LIBRE", example = "true") boolean disponible,
		@Schema(description = "LIBRE, OCUPADO (ya es de otro centro), RESERVADO (nombre que nunca es de un centro) "
				+ "o INVALIDO (no cumple 3 a 30 de minusculas, numeros o guiones, sin guion al borde)",
				example = "LIBRE")
		DisponibilidadDeSlug.Motivo motivo,
		@Schema(description = "El subdominio normalizado (minusculas, sin acentos): lo que la pantalla tiene que mostrar",
				example = "kine-norte")
		String slug) {

	public static DisponibilidadDeSlugResponse de(DisponibilidadDeSlug d) {
		return new DisponibilidadDeSlugResponse(d.disponible(), d.motivo(), d.slug());
	}
}
