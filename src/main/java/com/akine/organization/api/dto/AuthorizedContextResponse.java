package com.akine.organization.api.dto;

import com.akine.organization.spi.ActiveContext;
import com.akine.organization.spi.AuthorizedContext;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Optional;

/**
 * Un contexto de trabajo que la cuenta autenticada tiene habilitado.
 *
 * <p>El contexto es siempre el par Organizacion + Consultorio (ADR-0009): no existe "estar en
 * una organizacion" sin sede, porque toda operacion clinica ocurre en una.
 *
 * <p>Los nombres viajan junto a los ids porque este listado es exactamente lo que el usuario
 * ve para elegir donde trabajar. Resolverlos con una segunda llamada obligaria a pedir datos
 * de organizaciones antes de tener contexto en ninguna, que es el problema del huevo y la
 * gallina que este endpoint existe para romper.
 *
 * <p><b>Este endpoint no cambia el contexto.</b> Seleccionarlo renueva el token, y el token es
 * del modulo {@code identity}: la seleccion se publica en 01.02 como
 * {@code POST /api/v1/auth/context}. Publicarla aca obligaria a dos round-trips y a retirar
 * despues un endpoint ya publicado, que es un cambio incompatible de contrato (decision D-6).
 */
@Schema(description = "Contexto de trabajo habilitado para la cuenta autenticada")
public record AuthorizedContextResponse(

		@Schema(description = "Identificador de la organizacion", example = "1")
		long organizationId,

		@Schema(description = "Nombre de la organizacion", example = "Centro Kinesico Belgrano")
		String organizationName,

		@Schema(description = "Identificador del consultorio", example = "1")
		long consultorioId,

		@Schema(description = "Nombre del consultorio", example = "Sede Central")
		String consultorioName,

		@Schema(
				description = "true en el ultimo contexto que la cuenta eligio con POST "
						+ "/api/v1/auth/context, si sigue habilitado: es el que conviene "
						+ "preseleccionar al volver a entrar. A lo sumo un elemento lo trae en true; "
						+ "ninguno si la cuenta nunca eligio o si el elegido dejo de estar habilitado",
				example = "true")
		boolean lastSelected,

		@Schema(
				description = "true si el centro esta cerrado por falta de pago (suscripcion sin acceso) o "
						+ "cancelado; motivoSinAcceso dice cual. El contexto se muestra para explicar el motivo. "
						+ "Con falta de pago, solo quien tiene tenant:update en el centro puede elegirlo, "
						+ "y ese contexto solo alcanza las operaciones de pago; para el resto responde 404; uno "
						+ "cancelado no se elige nunca. "
						+ "Estos elementos van al final y nunca traen lastSelected en true",
				example = "false")
		boolean sinAcceso,

		@Schema(
				description = "Por que el centro no se puede usar; solo viene con sinAcceso=true. "
						+ "FALTA_DE_PAGO: cerrado por falta de pago, quien tiene tenant:update lo puede "
						+ "elegir para pagar. CANCELADA: la suscripcion del centro esta cancelada; no se "
						+ "elige (POST /api/v1/auth/context responde 404) y va despues de los de falta de "
						+ "pago. Ausente cuando sinAcceso=false",
				allowableValues = {MOTIVO_FALTA_DE_PAGO, MOTIVO_CANCELADA},
				nullable = true,
				example = "CANCELADA")
		String motivoSinAcceso) {

	public static final String MOTIVO_FALTA_DE_PAGO = "FALTA_DE_PAGO";
	public static final String MOTIVO_CANCELADA = "CANCELADA";

	public static AuthorizedContextResponse from(
			AuthorizedContext context, Optional<ActiveContext> ultimo) {
		boolean esElUltimo = ultimo
				.filter(activo -> activo.organizationId() == context.organizationId()
						&& activo.consultorioId() == context.consultorioId())
				.isPresent();
		return new AuthorizedContextResponse(
				context.organizationId(),
				context.organizationName(),
				context.consultorioId(),
				context.consultorioName(),
				esElUltimo,
				false,
				null);
	}

	/** Un contexto de un centro cerrado por falta de pago: visible, no elegible. */
	public static AuthorizedContextResponse sinAcceso(AuthorizedContext context) {
		return new AuthorizedContextResponse(
				context.organizationId(),
				context.organizationName(),
				context.consultorioId(),
				context.consultorioName(),
				false,
				true,
				MOTIVO_FALTA_DE_PAGO);
	}

	/** Un contexto de un centro con la suscripcion cancelada: se muestra con su motivo, nunca se elige. */
	public static AuthorizedContextResponse cancelada(AuthorizedContext context) {
		return new AuthorizedContextResponse(
				context.organizationId(),
				context.organizationName(),
				context.consultorioId(),
				context.consultorioName(),
				false,
				true,
				MOTIVO_CANCELADA);
	}
}
