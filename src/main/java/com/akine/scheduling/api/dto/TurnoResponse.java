package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.TurnoView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * Un turno reservado.
 *
 * <p>No lleva nombre ni documento del paciente, solo su id. Quien consulta un turno pide la ficha
 * por su propio endpoint; duplicarla aca la expondria en toda respuesta de agenda, incluida la de
 * un rol que puede ver turnos y no fichas.
 */
@Schema(name = "Turno", description = "Reserva de un slot. No es la prestacion: DP-05 separa Turno, Recepcion y Sesion.")
public record TurnoResponse(

		@Schema(example = "301")
		long id,

		@Schema(example = "7")
		long consultorioId,

		@Schema(example = "42")
		long ofertaId,

		@Schema(description = "Persona del padron para la que se reservo", example = "128")
		long personaId,

		@Schema(
				description = "Serie que genero este turno (AKINE E-3). Ausente en un turno suelto. "
						+ "Un turno de una serie conserva identidad, estado e historial propios: se "
						+ "cancela o se mueve solo, o junto con otros por `/series-de-turnos/{serieId}`.",
				example = "12")
		Long serieId,

		@Schema(
				description = "Cobertura del paciente elegida al reservar. Ausente si no se eligio: "
						+ "la recepcion usa entonces la primera que aplique. Es una preferencia, no un "
						+ "veredicto: si el dia del turno ya no aplica, la recepcion queda OBSERVADA.",
				example = "412")
		Long coberturaId,

		@Schema(description = "Membership del profesional. Ausente si la oferta no lo requiere.", example = "31")
		Long profesionalId,

		@Schema(
				description = "Box asignado. **Lo elige el servidor al reservar**, no la busqueda: "
						+ "elegirlo fuera de la transaccion que crea el turno seria una promesa que "
						+ "dos busquedas concurrentes rompen. Ausente si la oferta no requiere espacio.",
				example = "55")
		Long espacioId,

		@Schema(description = "Inicio, UTC", example = "2026-09-15T12:00:00Z")
		Instant inicio,

		@Schema(description = "Fin, UTC y EXCLUSIVO. Congelado al reservar: si despues se edita la duracion de la oferta, este turno no se mueve.", example = "2026-09-15T12:45:00Z")
		Instant fin,

		@Schema(
				description = "Estado de la RESERVA. Nunca dice que la atencion ocurrio: eso lo dice "
						+ "la Sesion. `CANCELADO` libera el lugar; `AUSENTE` **no**, porque la hora "
						+ "se consumio igual. **`EN_ESPERA` esta deprecado desde 0.63.0 y el servidor "
						+ "ya no lo emite**: la llegada y la espera son de la Recepcion (DP-16). Se "
						+ "conserva declarado una version para no romper al cliente generado.",
				allowableValues = {"RESERVADO", "CONFIRMADO", "EN_ESPERA", "CANCELADO", "AUSENTE"},
				example = "RESERVADO")
		String estado,

		@Schema(example = "2026-09-01T14:03:11Z")
		Instant reservadoEn,

		@Schema(description = "Ausente mientras el turno no se confirme. Una reprogramacion lo vuelve a vaciar: lo confirmado era otro horario.", example = "2026-09-01T14:05:00Z")
		Instant confirmadoEn,

		@Schema(description = "Por que se cancelo. Obligatorio al cancelar (DP-04), ausente en cualquier otro estado.", example = "El paciente aviso que no puede venir")
		String motivoCancelacion,

		@Schema(example = "2026-09-10T11:20:00Z")
		Instant canceladoEn,

		@Schema(description = "Cuando se registro que el paciente no vino", example = "2026-09-15T12:30:00Z")
		Instant ausenteEn,

		@Schema(description = "Ultima vez que el turno se movio de horario. El detalle completo esta en el historial.", example = "2026-09-12T09:00:00Z")
		Instant reprogramadoEn,

		@Schema(
				description = "**Deprecado desde 0.63.0.** La llegada es de la Recepcion (DP-16): "
						+ "leerla de `TurnoDelDia.recepcion`. Solo lo completa el `POST "
						+ "/{turnoId}/llegada` deprecado; en cualquier otra respuesta viaja ausente.",
				deprecated = true,
				example = "2026-09-15T11:52:00Z")
		Instant llegadaEn,

		@Schema(description = "Version para el control optimista. Se envia al cancelar, mover o marcar ausencia.", example = "0")
		long version,

		@Schema(description = "Caso clinico para el que se reservo. Ausente en una primera consulta.", example = "9")
		Long casoId,

		@Schema(description = "Plan de tratamiento para el que se reservo", example = "57")
		Long planId,

		@Schema(description = "`true` si se reservo sobre un horario ocupado, con autorizacion")
		boolean sobreturno,

		@Schema(description = "Observaciones administrativas del turno. **Nunca informacion clinica.**",
				example = "Trae los estudios")
		String observaciones,

		@Schema(description = "Turno original cuando este nace de un cambio de sede. Ausente si no es un "
				+ "traslado.", example = "4100")
		Long turnoOrigenId,

		@Schema(description = "Desde donde se reservo: AGENDA, DISPONIBILIDAD, PACIENTE (recepcion desde la ficha), "
				+ "PORTAL (el propio paciente), etc. Ausente en turnos viejos.", example = "PORTAL")
		String origen,

		@Schema(description = "Practica de la sede que se atiende y se cobra: la de la oferta al reservar, o "
				+ "la que puso la recepcion despues. Ausente en una clase grupal.", example = "412")
		Long practicaId,

		@Schema(description = "Nombre de la practica, del catalogo. Ausente si no tiene practica.",
				example = "Kinesiologia")
		String practicaNombre) {

	public static TurnoResponse de(TurnoView vista) {
		return new TurnoResponse(
				vista.id(), vista.consultorioId(), vista.ofertaId(), vista.personaId(), vista.serieId(),
				vista.coberturaId(),
				vista.profesionalId(), vista.espacioId(), vista.inicio(), vista.fin(),
				vista.estado(), vista.reservadoEn(), vista.confirmadoEn(),
				vista.motivoCancelacion(), vista.canceladoEn(), vista.ausenteEn(),
				vista.reprogramadoEn(), vista.llegadaEn(), vista.version(),
				vista.casoId(), vista.planId(), vista.sobreturno(),
				vista.observaciones(), vista.turnoOrigenId(), vista.origen(),
				vista.practicaId(), vista.practicaNombre());
	}
}
