package com.akine.organization.api.dto;

import com.akine.organization.application.SolicitudDePruebaView;
import com.akine.organization.domain.SolicitudDePrueba;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Pedido de prueba gratis, como lo ve la plataforma")
public record SolicitudDePruebaResponse(
		long id,
		String nombre,
		String apellido,
		String email,
		String telefono,
		String nombreCentro,
		String ciudad,
		boolean kinesiologia,
		boolean actividades,
		SolicitudDePrueba.Sedes sedes,
		boolean interesaIa,
		String comentario,
		SolicitudDePrueba.Estado estado,
		@Schema(description = "Motivo, si se descarto") String motivoDescarte,
		@Schema(description = "Centro creado, si se aprobo") Long organizationId,
		@Schema(description = "Cuando llego") Instant recibidaEn,
		@Schema(description = "Cuando se resolvio") Instant resueltaEn,
		long version,
		@io.swagger.v3.oas.annotations.media.Schema(description = "Nivel de IA que le interesa; nulo en pedidos anteriores a 0.220.0")
		com.akine.organization.spi.NivelIa nivelIa,
		@Schema(description = "Subdominio que propuso quien pidio la prueba; nulo si no propuso", example = "kine-norte",
				nullable = true)
		String slug) {

	public static SolicitudDePruebaResponse from(SolicitudDePruebaView s) {
		return new SolicitudDePruebaResponse(
				s.id(), s.nombre(), s.apellido(), s.email(), s.telefono(),
				s.nombreCentro(), s.ciudad(), s.kinesiologia(), s.actividades(),
				s.sedes(), s.interesaIa(), s.comentario(), s.estado(),
				s.motivoDescarte(), s.organizationId(), s.recibidaEn(), s.resueltaEn(),
				s.version(), s.nivelIa(), s.slug());
	}
}
