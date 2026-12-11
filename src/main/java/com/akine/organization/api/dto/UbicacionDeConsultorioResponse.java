package com.akine.organization.api.dto;

import com.akine.organization.application.ConsultorioView;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * La sede para ubicarla: nombre, direccion fisica, punto en el mapa y contacto (10/12/2026).
 *
 * <p>Es una lectura liviana de {@link ConsultorioResponse} para quien trabaja en la sede sin
 * administrarla (recepcion, profesionales): les alcanza para el "Como llegar" de un turno. Los campos
 * se llaman igual que en {@link ConsultorioResponse} para que el cliente los lea del mismo modo, y
 * no trae nada mas: ni datos fiscales, ni configuracion de agenda, ni version, ni motivo de baja.
 */
@Schema(description = "Nombre, direccion, ubicacion y contacto de una sede. Lectura liviana para "
		+ "quien trabaja en ella: los mismos campos que ConsultorioResponse, solo esos")
public record UbicacionDeConsultorioResponse(

		@Schema(description = "Identificador del consultorio", example = "1")
		long id,

		@Schema(description = "Organizacion a la que pertenece", example = "1")
		long organizationId,

		@Schema(description = "Nombre de la sede", example = "Sede Central")
		String name,

		@Schema(description = "Nombre corto para la agenda y los listados, si se cargo", example = "Norte")
		String alias,

		@Schema(description = "Pais de la direccion fisica, ISO 3166-1 alpha-2", example = "AR")
		String pais,

		@Schema(description = "Provincia o estado", example = "Cordoba")
		String provincia,

		@Schema(description = "Ciudad o localidad", example = "Cordoba")
		String ciudad,

		@Schema(description = "Calle", example = "Av. Colon")
		String calle,

		@Schema(description = "Altura", example = "1234")
		String numero,

		@Schema(description = "Codigo postal", example = "X5000")
		String codigoPostal,

		@Schema(description = "Piso, oficina o departamento", example = "Piso 2, Of. B")
		String piso,

		@Schema(description = "Indicaciones para llegar", example = "Frente a la plaza")
		String referencias,

		@Schema(description = "La direccion fisica en una linea, armada con las partes cargadas. "
				+ "null si no hay ninguna", example = "Av. Colon 1234, Cordoba")
		String direccionFormateada,

		@Schema(description = "Coordenadas de la sede. null si todavia no se ubico")
		UbicacionResponse ubicacion,

		@Schema(description = "Si la direccion fisica viaja en los avisos de turno al paciente",
				example = "true")
		boolean direccionPublica,

		@Schema(description = "Telefono de contacto, si se cargo", example = "+54 351 555-0000")
		String phone,

		@Schema(description = "Email de contacto, si se cargo", example = "sede@ejemplo.test")
		String contactEmail) {

	public static UbicacionDeConsultorioResponse from(ConsultorioView view) {
		return new UbicacionDeConsultorioResponse(
				view.id(),
				view.organizationId(),
				view.name(),
				view.alias(),
				view.pais(),
				view.provincia(),
				view.ciudad(),
				view.calle(),
				view.numero(),
				view.codigoPostal(),
				view.piso(),
				view.referencias(),
				view.direccionFormateada(),
				UbicacionResponse.from(view.ubicacion()),
				view.direccionPublica(),
				view.phone(),
				view.contactEmail());
	}
}
